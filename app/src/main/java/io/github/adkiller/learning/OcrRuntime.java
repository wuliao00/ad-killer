package io.github.adkiller.learning;

import ai.onnxruntime.*;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.os.SystemClock;
import io.github.adkiller.core.IdleModelGate;
import io.github.adkiller.core.OcrLine;
import io.github.adkiller.core.RoiTemplate;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Offline recognition of an explicitly selected line. NEVER detects/authorizes/dispatches an ad action.
 * Only model/dictionary/options are cached. No bitmap, ROI, tensor, recognized text or Context is retained.
 */
public final class OcrRuntime {
    private OcrRuntime(){}
    private static final String HASH="6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884";
    private static final int MODEL_BYTES=21234383;
    private static final Object LOCK=new Object();
    private static final IdleModelGate GATE=new IdleModelGate();
    private static final ScheduledThreadPoolExecutor CLEANER=new ScheduledThreadPoolExecutor(1,task->{
        Thread thread=new Thread(task,"private-ocr-release");thread.setDaemon(true);return thread;
    });
    static {CLEANER.setRemoveOnCancelPolicy(true);}
    private static ScheduledFuture<?> idle;
    private static Model cached;
    private static boolean busy,closing,closeFailed;
    public enum Failure { NONE, BUSY, INVALID, CANCELLED, UNAVAILABLE, SKIPPED }
    public enum State { ABSENT, BUSY, IDLE, CLOSING, CLOSE_FAILED }
    public static State state(){synchronized(LOCK){return closeFailed?State.CLOSE_FAILED:closing?State.CLOSING:busy?State.BUSY:cached==null?State.ABSENT:State.IDLE;}}
    public static final class Report {
        public final Failure failure;
        public final OcrLine.Text text;
        public final long loadNanos,inferenceNanos,wallNanos;
        public final boolean reusedModel;
        private Report(Failure failure,OcrLine.Text text,long load,long inference,long wall,boolean reused){
            this.failure=failure;this.text=text;loadNanos=load;inferenceNanos=inference;wallNanos=wall;reusedModel=reused;
        }
        public boolean complete(){return failure==Failure.NONE && text!=null;}
    }
    private static final class Model implements AutoCloseable {
        final OrtEnvironment environment;
        final OrtSession session;
        final OrtSession.SessionOptions options;
        final String[] dictionary;
        Model(OrtEnvironment environment,OrtSession session,OrtSession.SessionOptions options,String[] dictionary){
            this.environment=environment;this.session=session;this.options=options;this.dictionary=dictionary;
        }
        @Override public void close()throws OrtException{
            try{session.close();}finally{options.close();}
        }
    }
    private static void current(BooleanSupplier allowed){
        if(Thread.currentThread().isInterrupted() || !allowed.getAsBoolean())throw new CancellationException();
    }
    private static Model load(AssetManager assets,BooleanSupplier allowed)throws Exception{
        byte[] bytes=new byte[MODEL_BYTES];int at=0;
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream input=assets.open("ocr/recognition.onnx")){
            while(at<bytes.length){
                current(allowed);int count=input.read(bytes,at,Math.min(8192,bytes.length-at));
                if(count<1)throw new IllegalArgumentException("Incomplete OCR asset");
                digest.update(bytes,at,count);at+=count;
            }
            if(input.read()!=-1)throw new IllegalArgumentException("Oversize OCR asset");
        }
        StringBuilder hex=new StringBuilder();for(byte value:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",value&255));
        if(!HASH.contentEquals(hex))throw new IllegalArgumentException("OCR asset identity mismatch");
        current(allowed);
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options=new OrtSession.SessionOptions();OrtSession session=null;
        try{
            // Do not cache allocator arenas containing image-derived intermediate tensors
            // for the entire model idle lifetime. Freed memory is NOT secure erasure.
            options.addCPU(false);options.setCPUArenaAllocator(false);
            options.setMemoryPatternOptimization(false);
            options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);
            options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            options.addConfigEntry("session.intra_op.allow_spinning","0");
            options.addConfigEntry("session.inter_op.allow_spinning","0");
            session=env.createSession(bytes,options);
            if(session.getNumInputs()!=1 || session.getNumOutputs()!=1 || !session.getInputNames().contains("x"))
                throw new IllegalArgumentException("Unexpected OCR signature");
            current(allowed);
            return new Model(env,session,options,OcrLine.dictionary(session.getMetadata().getCustomMetadata().get("character")));
        }catch(Exception|LinkageError|OutOfMemoryError failure){
            try{if(session!=null)session.close();}
            catch(Exception|LinkageError|OutOfMemoryError cleanupFailed){synchronized(LOCK){closeFailed=true;}}
            finally{
                try{options.close();}catch(RuntimeException cleanupFailed){synchronized(LOCK){closeFailed=true;}}
            }
            throw failure;
        }
    }
    /** Coarse luminance-range pre-screen over the ROI. True when the region is near-uniform and holds
     * no readable text, so OCR inference can be skipped. Bounded reads; never authorizes an action. */
    private static boolean lowContrast(Bitmap bitmap,RoiTemplate.Roi roi,BooleanSupplier allowed){
        try{
            int w=bitmap.getWidth(),h=bitmap.getHeight();
            if(roi.left<0 || roi.top<0 || roi.right>w || roi.bottom>h || roi.right<=roi.left || roi.bottom<=roi.top)
                return false;
            int min=255,max=0,stride=Math.max(1,Math.max(roi.right-roi.left,roi.bottom-roi.top)/32);
            int[] row=new int[roi.right-roi.left];
            for(int y=roi.top;y<roi.bottom;y+=stride){
                if(!allowed.getAsBoolean() || bitmap.isRecycled())return false;
                bitmap.getPixels(row,0,row.length,roi.left,y,row.length,1);
                for(int x=0;x<row.length;x+=stride){
                    int argb=row[x];if((argb>>>24)!=255)return false;
                    int value=(77*((argb>>>16)&255)+150*((argb>>>8)&255)+29*(argb&255)+128)>>8;
                    if(value<min)min=value;if(value>max)max=value;
                }
            }
            return max-min<20;
        }catch(RuntimeException|OutOfMemoryError unavailable){return false;}
    }
    /** Called only by a bounded background worker. One native inference at a time, never waits
     * for another image. Native run cannot be hard-preempted; expiry/cancel discards its output.
     */
    public static Report recognize(AssetManager assets,Bitmap bitmap,RoiTemplate.Roi roi,BooleanSupplier allowed){
        if(assets==null || bitmap==null || roi==null || allowed==null)
            return new Report(Failure.INVALID,null,-1,-1,0,false);
        // Contrast pre-screen: a near-uniform ROI carries no readable text, so loading and running the
        // 21MB model would only spend budget to yield nothing. Sample a coarse luminance range first and
        // skip inference entirely. Bounded pixel reads; never an action decision.
        if(lowContrast(bitmap,roi,allowed))
            return new Report(Failure.SKIPPED,null,-1,-1,0,false);
        long started=System.nanoTime(),load=-1,inference=-1;boolean reused;Model model;
        synchronized(LOCK){
            if(closeFailed)return new Report(Failure.UNAVAILABLE,null,-1,-1,0,false);
            if(GATE.begin()==0)return new Report(Failure.BUSY,null,-1,-1,0,false);
            busy=true;if(idle!=null){idle.cancel(false);idle=null;}model=cached;reused=model!=null;
        }
        Failure failure=Failure.UNAVAILABLE;OcrLine.Text text=null;
        try{
            current(allowed);
            // Real resize before model load; bad/transparent/long/expired ROI never loads weights.
            OcrLine.Input input=OcrLine.prepare(new OcrLine.Rows(){
                public int width(){return bitmap.getWidth();}public int height(){return bitmap.getHeight();}
                public void read(int[] row,int left,int y,int width){
                    current(allowed);if(bitmap.isRecycled())throw new IllegalStateException("Expired OCR bitmap");
                    bitmap.getPixels(row,0,width,left,y,width,1);current(allowed);
                }
            },roi,allowed);
            if(model==null){
                long start=System.nanoTime();model=load(assets,allowed);load=System.nanoTime()-start;
                synchronized(LOCK){cached=model;}
            }else load=0;
            current(allowed);
            try(OnnxTensor tensor=OnnxTensor.createTensor(model.environment,FloatBuffer.wrap(input.bgr),new long[]{1,3,48,320})){
                long start=System.nanoTime();
                try(OrtSession.Result result=model.session.run(Collections.singletonMap("x",tensor))){
                    inference=System.nanoTime()-start;current(allowed);
                    Object value=result.get(0).getValue();
                    if(!(value instanceof float[][][]) || ((float[][][])value).length!=1)
                        throw new IllegalArgumentException("Unexpected OCR output rank");
                    text=OcrLine.decode(((float[][][])value)[0],model.dictionary,allowed);
                }
            }
            current(allowed);failure=Failure.NONE;
        }catch(CancellationException cancelled){failure=Failure.CANCELLED;text=null;}
        catch(IllegalArgumentException invalid){failure=Failure.INVALID;text=null;}
        catch(Exception|LinkageError|OutOfMemoryError unavailable){text=null;}
        finally{
            long fallback=0;
            synchronized(LOCK){
                busy=false;long token=GATE.finish(SystemClock.elapsedRealtime());
                if(cached!=null){
                    try{idle=CLEANER.schedule(()->expire(token,false),IdleModelGate.IDLE_MS,TimeUnit.MILLISECONDS);}
                    catch(RuntimeException|OutOfMemoryError schedulerUnavailable){fallback=token;}
                }
            }
            // Do not retain an unscheduled model indefinitely if timer allocation fails.
            if(fallback!=0)expire(fallback,true);
        }
        return new Report(failure,text,load,inference,System.nanoTime()-started,reused);
    }
    private static void expire(long token,boolean immediately){
        Model detached;
        synchronized(LOCK){
            if(cached==null || !GATE.expire(token,immediately?-1:SystemClock.elapsedRealtime()))return;
            detached=cached;cached=null;closing=true;idle=null;
        }
        boolean failed=false;
        try{detached.close();}catch(Exception|LinkageError|OutOfMemoryError unavailable){failed=true;}
        finally{synchronized(LOCK){closeFailed=failed;closing=false;GATE.closed();}}
    }
}
