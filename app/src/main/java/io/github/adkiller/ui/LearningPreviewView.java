package io.github.adkiller.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import io.github.adkiller.R;
import io.github.adkiller.core.LearningFrame;
import java.util.ArrayDeque;

/** Touches operate on a frozen bitmap, never dispatch to the source app. At most 128 trace points. */
public final class LearningPreviewView extends View {
    public interface Listener { void selected(LearningFrame.Point point,LearningFrame.Target target); }
    private Bitmap bitmap;
    private final LearningFrame frame;
    private final Listener listener;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final ArrayDeque<LearningFrame.Point> trace=new ArrayDeque<>();
    private LearningFrame.Target target;
    private boolean gesture;
    public LearningPreviewView(Context context,Bitmap bitmap,LearningFrame frame,Listener listener) {
        super(context);this.bitmap=bitmap;this.frame=frame;this.listener=listener;
        setContentDescription(context.getString(R.string.learn_preview_description));
        setClickable(true);setFocusable(true);setBackgroundColor(0xFF17221E);
    }
    public void select(LearningFrame.Target selected) {
        target=selected;trace.clear();
        LearningFrame.Point p=selected==null?null:new LearningFrame.Point((selected.left+selected.right)/2,(selected.top+selected.bottom)/2);
        if(p!=null)trace.add(p);listener.selected(p,selected);invalidate();
    }
    public void clear() {bitmap=null;target=null;trace.clear();invalidate();}
    private float scale() {return Math.min((float)getWidth()/frame.width,(float)getHeight()/frame.height);}
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);if(bitmap==null || getWidth()==0 || getHeight()==0)return;
        float s=scale(),dx=(getWidth()-frame.width*s)/2,dy=(getHeight()-frame.height*s)/2;
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xFFFFFFFF);
        canvas.drawBitmap(bitmap,null,new RectF(dx,dy,dx+frame.width*s,dy+frame.height*s),paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3*getResources().getDisplayMetrics().density);
        paint.setColor(0xFFFFC107);
        if(target!=null)canvas.drawRect(dx+(target.left-frame.left)*s,dy+(target.top-frame.top)*s,
                dx+(target.right-frame.left)*s,dy+(target.bottom-frame.top)*s,paint);
        Path path=new Path();boolean first=true;
        for(LearningFrame.Point p:trace){float x=dx+(p.x-frame.left)*s,y=dy+(p.y-frame.top)*s;
            if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);
        }
        paint.setColor(0xFF00E5FF);canvas.drawPath(path,paint);
        LearningFrame.Point last=trace.peekLast();
        if(last!=null){float x=dx+(last.x-frame.left)*s,y=dy+(last.y-frame.top)*s;
            canvas.drawLine(x-12,y,x+12,y,paint);canvas.drawLine(x,y-12,x,y+12,paint);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(bitmap==null)return false;
        if(e.getPointerCount()!=1 || e.getActionMasked()==MotionEvent.ACTION_CANCEL){gesture=false;select(null);return true;}
        if(e.getActionMasked()!=MotionEvent.ACTION_DOWN && !gesture)return true;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:gesture=true;trace.clear();getParent().requestDisallowInterceptTouchEvent(true);break;
            case MotionEvent.ACTION_MOVE:break;
            case MotionEvent.ACTION_UP:gesture=false;performClick();break;
            default:return true;
        }
        LearningFrame.Point p=frame.point(e.getX(),e.getY(),getWidth(),getHeight());target=frame.hit(p);
        if(p!=null){if(trace.size()>=128)trace.removeFirst();trace.addLast(p);}
        else trace.clear();
        listener.selected(p,target);invalidate();return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
