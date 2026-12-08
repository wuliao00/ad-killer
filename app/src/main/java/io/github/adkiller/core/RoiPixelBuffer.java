package io.github.adkiller.core;

import java.util.function.BooleanSupplier;

/** Private, one-worker ROI reader. No full-frame copy, resampling, persistence or action authority.
 * Small component ROIs use one rectangular source read instead of one native call per grid row.
 * Larger/tall ROIs keep the original single-row strategy. All coordinates remain source pixels.
 */
public final class RoiPixelBuffer implements RoiTemplate.Pixels {
    public static final int MAX_BULK_PIXELS=16384,MAX_BULK_ROWS=64;
    @FunctionalInterface public interface Source {
        /** Fill exactly width*height pixels in row-major order, or throw. Never retain destination. */
        void read(int[] destination,int left,int top,int width,int height);
    }
    private final int width,height;
    private final Source source;
    private final BooleanSupplier current;
    final RoiTemplate.Budget budget;
    private RoiTemplate.Roi roi;
    private int[] buffer;
    private int rowWidth,rows,cachedTop=-1,observedY=-1,reads;
    private boolean failed;
    public RoiPixelBuffer(int width,int height,Source source,BooleanSupplier current,RoiTemplate.Budget budget){
        if(width<1 || height<1 || width>8192 || height>8192 || (long)width*height>8000000
                || source==null || current==null || budget==null)throw new IllegalArgumentException("Invalid private pixel source");
        this.width=width;this.height=height;this.source=source;this.current=current;this.budget=budget;
    }
    @Override public int width(){return width;}
    @Override public int height(){return height;}
    @Override public void prepare(RoiTemplate.Roi selected){
        // Clear the old view BEFORE validation; a bad replacement must never expose previous pixels.
        roi=null;buffer=null;cachedTop=observedY=-1;rowWidth=rows=0;
        try{
            ensureCurrent();
            if(selected==null || selected.left<0 || selected.top<0 || selected.right<=selected.left
                    || selected.bottom<=selected.top || selected.right>width || selected.bottom>height)
                throw new IllegalArgumentException("Invalid private pixel ROI");
            rowWidth=selected.right-selected.left;int selectedHeight=selected.bottom-selected.top;
            // Components sample every source row when height<=64, so bulk reads NO extra rows.
            rows=selectedHeight<=MAX_BULK_ROWS && (long)rowWidth*selectedHeight<=MAX_BULK_PIXELS?selectedHeight:1;
            buffer=new int[rowWidth*rows];roi=selected;
        }catch(RuntimeException unavailable){fail();throw unavailable;}
    }
    @Override public int argb(int x,int y){
        try{
            if(failed || roi==null || buffer==null || x<roi.left || x>=roi.right || y<roi.top || y>=roi.bottom)
                throw new IllegalStateException("Private pixel read outside prepared ROI");
            // Retain the old per-source-row revocation cadence even on a cache hit. A bulk cache
            // must not turn cancellation/expiry into permission to keep reading a frozen image.
            boolean changedRow=y!=observedY;
            if(changedRow)ensureCurrent();
            if(cachedTop<0 || y<cachedTop || y>=cachedTop+rows){
                int top=rows==1?y:roi.top;
                // Charge the actual native pixel transfer BEFORE it starts, not merely the
                // logical 64-column samples. Read completion checks the SAME clock/allowance.
                budget.tick(buffer.length);reads++;
                source.read(buffer,roi.left,top,rowWidth,rows);
                budget.tick(1);
                // Never publish even a filled cache when the generation changed during native IPC.
                ensureCurrent();cachedTop=top;
            }else if(changedRow)ensureCurrent();
            observedY=y;
            return buffer[(y-cachedTop)*rowWidth+x-roi.left];
        }catch(RuntimeException unavailable){fail();throw unavailable;}
    }
    private void ensureCurrent(){
        if(failed || Thread.currentThread().isInterrupted() || !current.getAsBoolean())
            throw new IllegalStateException("Private pixel source expired");
    }
    private void fail(){failed=true;roi=null;buffer=null;cachedTop=observedY=-1;}
    /** Anonymous counters only; reading them cannot renew a budget or authorize any pixel read. */
    public int sourceReads(){return reads;}
    public int bufferedPixels(){return buffer==null?0:buffer.length;}
}
