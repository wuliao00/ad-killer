package io.github.adkiller.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable, bounded learning metadata. No screenshot bytes or arbitrary page text. */
public final class LearningFrame {
    public static final int MAX_NODES = 300;
    public static final long ARM_MS = 15000, KEEP_MS = 60000;
    public final String packageName;
    public final int left, top, width, height;
    public final long revision;
    public final List<Target> targets;

    public static final class Target {
        public final int left, top, right, bottom;
        public final String label, viewId;
        public final boolean textOnly;
        public Target(int left, int top, int right, int bottom, String label, String viewId, boolean textOnly) {
            this.left=left; this.top=top; this.right=right; this.bottom=bottom;
            this.label=label; this.viewId=viewId; this.textOnly=textOnly;
        }
        public boolean contains(int x,int y) { return x>=left && x<right && y>=top && y<bottom; }
    }
    public static final class Point {
        public final int x,y;
        public Point(int x,int y) { this.x=x;this.y=y; }
    }
    public LearningFrame(String pkg, int left, int top, int width, int height, long revision, List<Target> targets) {
        if(!Rule.validPackage(pkg) || left<0 || top<0 || width<1 || height<1 || width>8192 || height>8192
                || (long)left+width>32768 || (long)top+height>32768 || targets.size()>MAX_NODES)
            throw new IllegalArgumentException("Invalid learning frame");
        this.packageName=pkg;this.left=left;this.top=top;this.width=width;this.height=height;this.revision=revision;
        List<Target> checked=new ArrayList<>();
        for(Target t:targets) {
            if(t==null || t.label==null || t.label.length()>32 || !Policy.builtInMatches(t.label)
                    || !Policy.safeBounds(t.left,t.top,t.right,t.bottom,left,top,left+width,top+height))
                throw new IllegalArgumentException("Unsafe learning target");
            // Reuse native rule validation: no foreign IDs or sensitive labels can become a draft.
            new Rule("learn-validation",pkg,t.label,t.viewId,false,t.textOnly);
            checked.add(t);
        }
        this.targets=Collections.unmodifiableList(checked);
    }
    /** Fit-center mapping; rejects letterbox, non-finite input and right/bottom edge overflow. */
    public Point point(float x,float y,int viewWidth,int viewHeight) {
        if(!Float.isFinite(x)||!Float.isFinite(y)||viewWidth<1||viewHeight<1)return null;
        double scale=Math.min((double)viewWidth/width,(double)viewHeight/height);
        double dx=(viewWidth-width*scale)/2,dy=(viewHeight-height*scale)/2;
        double px=(x-dx)/scale,py=(y-dy)/scale;
        if(px<0||py<0||px>=width||py>=height)return null;
        return new Point(left+(int)px,top+(int)py);
    }
    public Target hit(Point p) {
        if(p==null)return null;
        Target best=null;long area=Long.MAX_VALUE;
        for(Target t:targets)if(t.contains(p.x,p.y)) {
            long candidate=(long)(t.right-t.left)*(t.bottom-t.top);
            if(candidate<area){area=candidate;best=t;}
        }
        return best;
    }
    public Rule draft(Target target,String id) {
        if(!targets.contains(target))throw new IllegalArgumentException("Target is not in this frame");
        return new Rule(id,packageName,target.label,target.viewId,false,target.textOnly);
    }
    public static boolean fresh(long now,long capturedAt) {
        return capturedAt>=0 && now>=capturedAt && now-capturedAt<KEEP_MS;
    }
}
