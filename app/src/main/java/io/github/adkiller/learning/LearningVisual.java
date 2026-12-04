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
    private LearningVisual(){}
    /** Null means both workers are occupied; never queue a screenshot or fall back to the UI thread. */
    public static Future<?> analyze(Bitmap bitmap,LearningFrame frame,LearningFrame.Target selected,
            BooleanSupplier current,Consumer<RoiTemplate.Result> completed){
        if(bitmap==null || frame==null || !frame.targets.contains(selected) || frame.targets.size()>32
                || current==null || completed==null)return null;
        try{return WORKERS.submit(()->{
            RoiTemplate.Result result;
            try{
                RoiTemplate.Pixels pixels=new RoiTemplate.Pixels(){
                    public int width(){return bitmap.getWidth();}
                    public int height(){return bitmap.getHeight();}
                    public int argb(int x,int y){
                        if(!current.getAsBoolean() || bitmap.isRecycled())throw new IllegalStateException("Expired private image");
                        return bitmap.getPixel(x,y);
                    }
                };
                if(!current.getAsBoolean() || bitmap.isRecycled() || bitmap.getWidth()!=frame.width || bitmap.getHeight()!=frame.height)return;
                RoiTemplate.Budget budget=new RoiTemplate.Budget(1000000,150000000L);
                RoiTemplate template=RoiTemplate.capture(pixels,roi(frame,selected),budget);
                List<RoiTemplate.Roi> candidates=new ArrayList<>();
                for(LearningFrame.Target target:frame.targets)candidates.add(roi(frame,target));
                result=template.compare(pixels,candidates,budget);
            }catch(RuntimeException|OutOfMemoryError unavailable){
                // A null result is incomplete, never a zero-hit recognition result.
                result=null;
            }
            if(current.getAsBoolean() && !Thread.currentThread().isInterrupted())completed.accept(result);
        });}catch(RejectedExecutionException busy){return null;}
    }
    private static RoiTemplate.Roi roi(LearningFrame frame,LearningFrame.Target target){
        return new RoiTemplate.Roi(target.left-frame.left,target.top-frame.top,target.right-frame.left,target.bottom-frame.top);
    }
}
