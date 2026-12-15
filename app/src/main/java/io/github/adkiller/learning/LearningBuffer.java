package io.github.adkiller.learning;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import io.github.adkiller.core.LearningFrame;

/** One memory-only slot. Ownership transfers once to a private foreground preview; never serialized. */
public final class LearningBuffer {
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static Result pending;
    private static final Runnable EXPIRE=LearningBuffer::clear;
    private LearningBuffer() {}
    public static final class Result {
        public final Bitmap bitmap;
        public final LearningFrame frame;
        public final long capturedAt;
        private Result(Bitmap bitmap,LearningFrame frame,long capturedAt) {
            this.bitmap=bitmap;this.frame=frame;this.capturedAt=capturedAt;
        }
    }
    public static synchronized void publish(Bitmap bitmap,LearningFrame frame) {
        if(bitmap==null || bitmap.isRecycled() || bitmap.getWidth()!=frame.width || bitmap.getHeight()!=frame.height)
            throw new IllegalArgumentException("Screenshot dimensions differ from node window");
        clear();
        pending=new Result(bitmap,frame,SystemClock.elapsedRealtime());
        MAIN.postDelayed(EXPIRE,LearningFrame.KEEP_MS);
    }
    public static synchronized boolean available() {
        if(pending!=null && !LearningFrame.fresh(SystemClock.elapsedRealtime(),pending.capturedAt))clear();
        return pending!=null;
    }
    public static synchronized Result take() {
        if(!available())return null;
        Result result=pending;pending=null;MAIN.removeCallbacks(EXPIRE);return result;
    }
    public static synchronized void clear() {
        MAIN.removeCallbacks(EXPIRE);
        // This bitmap has never been handed to a View. Preview-owned images are released separately.
        if(pending!=null)pending.bitmap.recycle();
        pending=null;
    }
}
