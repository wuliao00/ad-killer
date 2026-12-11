package io.github.adkiller.learning;

import android.graphics.Bitmap;
import io.github.adkiller.core.LearningFrame;
import io.github.adkiller.core.RoiTemplate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Explicit analysis of an already frozen private image, never a screenshot or action request. */
public final class LearningVisual {
    private static final ThreadPoolExecutor WORKERS=new ThreadPoolExecutor(0,2,60,TimeUnit.SECONDS,
            new SynchronousQueue<>(),task->{Thread thread=new Thread(task,"private-roi-analysis");thread.setDaemon(true);return thread;},new ThreadPoolExecutor.AbortPolicy());
    private static final ThreadPoolExecutor COMPONENT_WORKERS=new ThreadPoolExecutor(0,2,60,TimeUnit.SECONDS,
            new SynchronousQueue<>(),task->{Thread thread=new Thread(task,"private-roi-components");thread.setDaemon(true);
            // Bounded structural inspection is short and user-initiated. Isolate the highest
            // scheduling priority to this pool so its wall-clock deadline is not delayed by
            // unrelated work; other visual work and the UI keep the normal priority. No budget
            // or recognition result is changed. Daemon threads still idle-release after 60 seconds.
            try{thread.setPriority(Thread.MAX_PRIORITY);}catch(RuntimeException priorityUnsupported){ /* Keep the default priority. */ }
            return thread;},new ThreadPoolExecutor.AbortPolicy());
    private LearningVisual(){}
    /** Null means both private workers are occupied; never queue a screenshot or fall back to the UI thread. */
    public static Future<?> analyze(Bitmap bitmap,LearningFrame frame,LearningFrame.Target selected,
            BooleanSupplier current,Consumer<RoiTemplate.Result> completed){
        if(bitmap==null || frame==null || !frame.targets.contains(selected) || frame.targets.size()>32
                || current==null || completed==null)return null;
        try{return WORKERS.submit(()->{
            RoiTemplate.Result result;
            try{
                RoiTemplate.Pixels pixels=pixels(bitmap,current);
                if(!current.getAsBoolean())return;
                if(bitmap.isRecycled() || bitmap.getWidth()!=frame.width || bitmap.getHeight()!=frame.height)
                    throw new IllegalStateException("Private image no longer readable");
                RoiTemplate.Budget budget=new RoiTemplate.Budget(1000000,150000000L);
                List<RoiTemplate.Roi> candidates=new ArrayList<>();
                for(LearningFrame.Target target:frame.targets)candidates.add(roi(frame,target));
                result=RoiTemplate.analyze(pixels,roi(frame,selected),candidates,budget);
            }catch(RuntimeException|OutOfMemoryError unavailable){
                // A null result is incomplete, never a zero-hit recognition result.
                result=null;
            }
            if(current.getAsBoolean() && !Thread.currentThread().isInterrupted())completed.accept(result);
        });}catch(RejectedExecutionException busy){return null;}
    }
    /** Ephemeral relative metrics only, kept with the existing generation-scoped callback. */
    public static final class ComponentInspection {
        public final io.github.adkiller.core.RoiComponents.Result result;
        public final io.github.adkiller.core.WorkTiming timing;
        public final int sourceReads,bufferedPixels;
        public final io.github.adkiller.core.WorkerRuntimeCounters runtimeDelta;
        private ComponentInspection(io.github.adkiller.core.RoiComponents.Result result,io.github.adkiller.core.WorkTiming timing,
                int sourceReads,int bufferedPixels,io.github.adkiller.core.WorkerRuntimeCounters runtimeDelta){
            this.result=result;this.timing=timing;this.sourceReads=sourceReads;this.bufferedPixels=bufferedPixels;this.runtimeDelta=runtimeDelta;
        }
    }
    private static long threadCpuNanos(){
        try{return android.os.Debug.threadCpuTimeNanos();}catch(RuntimeException unsupported){return -1;}
    }
    /** Separate explicit structural inspection of the selected ROI; not an implicit L3 fallback. */
    public static Future<?> components(Bitmap bitmap,LearningFrame frame,LearningFrame.Target selected,
            BooleanSupplier current,Consumer<ComponentInspection> completed){
        if(bitmap==null || frame==null || !frame.targets.contains(selected) || frame.targets.size()>32
                || current==null || completed==null)return null;
        try{return COMPONENT_WORKERS.submit(()->{
            io.github.adkiller.core.RoiComponents.Result report=null;
            io.github.adkiller.core.RoiPixelBuffer buffer=null;
            if(!current.getAsBoolean())return;
            long wallStart=System.nanoTime(),cpuStart=threadCpuNanos();
            io.github.adkiller.core.WorkerRuntimeCounters runtimeBefore=null;
            try{
                validate(bitmap,frame);
                // Start BEFORE constructing the adapter. Allocation and all native reads stay
                // within the original shared deadline, never deferred to an uncharged pre-pass.
                RoiTemplate.Budget budget=new RoiTemplate.Budget(1000000,150000000L);
                // Debug observer overhead is charged too, never moved before the deadline.
                // Release capture is a no-op; neither snapshot decides recognition or deadlines.
                runtimeBefore=ComponentRuntimeProbe.capture();
                buffer=new io.github.adkiller.core.RoiPixelBuffer(bitmap.getWidth(),bitmap.getHeight(),
                        (destination,left,top,width,height)->{
                            if(bitmap.isRecycled())throw new IllegalStateException("Private image no longer readable");
                            bitmap.getPixels(destination,0,width,left,top,width,height);
                        },current,budget);
                report=io.github.adkiller.core.RoiComponents.analyze(buffer,roi(frame,selected),budget);
            }catch(RuntimeException|OutOfMemoryError unavailable){ /* No partial structural report. */ }
            long cpuEnd=threadCpuNanos(),wallEnd=System.nanoTime();
            io.github.adkiller.core.WorkerRuntimeCounters runtimeDelta=io.github.adkiller.core.WorkerRuntimeCounters.between(
                    runtimeBefore,ComponentRuntimeProbe.capture());
            // Measurement surrounds the worker operation, NOT queue wait or UI delivery. It never
            // replaces the 150ms kernel deadline or renews it after allocation/native reads.
            io.github.adkiller.core.WorkTiming timing=io.github.adkiller.core.WorkTiming.between(wallStart,wallEnd,cpuStart,cpuEnd);
            boolean callbackEligible=current.getAsBoolean() && !Thread.currentThread().isInterrupted();
            // Include completed failures and revoked-at-end work, not just successful UI deliveries.
            // Bounded scalar diagnostics cannot change the original result or authorize an action.
            try{LearningPerformance.componentCompleted(timing,report,callbackEligible);}
            catch(RuntimeException|OutOfMemoryError diagnosticsUnavailable){ /* Diagnostics must not replace a result. */ }
            if(callbackEligible && current.getAsBoolean() && !Thread.currentThread().isInterrupted())
                completed.accept(new ComponentInspection(report,timing,buffer==null?0:buffer.sourceReads(),buffer==null?0:buffer.bufferedPixels(),runtimeDelta));
        });}catch(RejectedExecutionException busy){return null;}
    }
    /** Explicit recognition-only on the existing private frame; no new screenshot or action path. */
    public static Future<?> recognize(android.content.res.AssetManager assets,Bitmap bitmap,LearningFrame frame,
            LearningFrame.Target selected,BooleanSupplier current,Consumer<OcrRuntime.Report> completed){
        if(assets==null || bitmap==null || frame==null || !frame.targets.contains(selected)
                || frame.targets.size()>32 || current==null || completed==null)return null;
        try{return WORKERS.submit(()->{
            if(!current.getAsBoolean() || Thread.currentThread().isInterrupted())return;
            OcrRuntime.Report report=null;
            try{validate(bitmap,frame);report=OcrRuntime.recognize(assets,bitmap,roi(frame,selected),current);}
            catch(RuntimeException|OutOfMemoryError unavailable){ /* No partial text from a mismatched private frame. */ }
            if(current.getAsBoolean() && !Thread.currentThread().isInterrupted())completed.accept(report);
        });}catch(RejectedExecutionException busy){return null;}
    }
    /** Explicit extraction only; caller must separately confirm and publish to its scoped memory slot. */
    public static Future<?> remember(Bitmap bitmap,LearningFrame frame,LearningFrame.Target selected,
            BooleanSupplier current,Consumer<RoiTemplate.Extraction> completed){
        if(bitmap==null || frame==null || !frame.targets.contains(selected) || current==null || completed==null)return null;
        try{return WORKERS.submit(()->{
            RoiTemplate.Extraction extraction=null;
            try{
                if(!current.getAsBoolean())return;
                validate(bitmap,frame);
                extraction=RoiTemplate.extract(pixels(bitmap,current),roi(frame,selected),new RoiTemplate.Budget(1000000,150000000L));
            }catch(RuntimeException|OutOfMemoryError unavailable){ /* No partial reference. */ }
            if(current.getAsBoolean() && !Thread.currentThread().isInterrupted())completed.accept(extraction);
        });}catch(RejectedExecutionException busy){return null;}
    }
    /** Recognition only against a different explicitly captured image; no implicit screenshot request. */
    public static Future<?> compare(io.github.adkiller.core.VisualReference.Snapshot reference,Bitmap bitmap,LearningFrame frame,
            BooleanSupplier current,Consumer<RoiTemplate.Result> completed){
        if(reference==null || bitmap==null || frame==null || frame.targets.size()>32 || current==null || completed==null)return null;
        try{return WORKERS.submit(()->{
            RoiTemplate.Result report=null;
            try{
                if(!current.getAsBoolean())return;
                validate(bitmap,frame);List<RoiTemplate.Roi> candidates=new ArrayList<>();
                for(LearningFrame.Target target:reference.candidates(frame))candidates.add(roi(frame,target));
                report=reference.template.compare(pixels(bitmap,current),candidates,new RoiTemplate.Budget(1000000,150000000L));
            }catch(RuntimeException|OutOfMemoryError unavailable){ /* Incomplete, not a negative match. */ }
            if(current.getAsBoolean() && !Thread.currentThread().isInterrupted())completed.accept(report);
        });}catch(RejectedExecutionException busy){return null;}
    }
    private static void validate(Bitmap bitmap,LearningFrame frame){
        if(bitmap.isRecycled() || bitmap.getWidth()!=frame.width || bitmap.getHeight()!=frame.height)
            throw new IllegalStateException("Private image no longer readable");
    }
    private static RoiTemplate.Pixels pixels(Bitmap bitmap,BooleanSupplier current){
        return new RoiTemplate.Pixels(){
                    private int[] row;
                    private int left,lastY=-1;
                    public int width(){return bitmap.getWidth();}
                    public int height(){return bitmap.getHeight();}
                    public void prepare(RoiTemplate.Roi roi){
                        left=roi.left;row=new int[roi.right-roi.left];lastY=-1;
                    }
                    public int argb(int x,int y){
                        if(y!=lastY){
                            if(!current.getAsBoolean() || bitmap.isRecycled())throw new IllegalStateException("Expired private image");
                            // Only one validated ROI row, not a second full-frame copy. At most 8192 ints.
                            bitmap.getPixels(row,0,row.length,left,y,row.length,1);lastY=y;
                            if(!current.getAsBoolean())throw new IllegalStateException("Expired private image");
                        }
                        return row[x-left];
                    }
                };
    }
    private static RoiTemplate.Roi roi(LearningFrame frame,LearningFrame.Target target){
        return new RoiTemplate.Roi(target.left-frame.left,target.top-frame.top,target.right-frame.left,target.bottom-frame.top);
    }
}
