package io.github.adkiller.core;

import java.util.*;

/** One explicitly confirmed, memory-only descriptor; never an executable rule or a bitmap owner. */
public final class VisualReference {
    private Snapshot value;
    private long generation,lastSeen=-1;
    public static final class Snapshot {
        public final RoiTemplate template;
        public final long capturedAt;
        private final String pkg,label,id,policy;
        private final int width,height;
        private final boolean textOnly;
        private Snapshot(RoiTemplate template,LearningFrame frame,LearningFrame.Target target,String policy,long capturedAt){
            this.template=template;this.capturedAt=capturedAt;pkg=frame.packageName;label=target.label;id=target.viewId;
            textOnly=target.textOnly;width=frame.width;height=frame.height;this.policy=policy;
        }
        private boolean context(LearningFrame frame){return frame!=null && pkg.equals(frame.packageName) && width==frame.width && height==frame.height;}
        /** Node identity and existing safety candidates constrain proposals; image similarity adds no authority. */
        public List<LearningFrame.Target> candidates(LearningFrame frame){
            if(!context(frame) || frame.targets.size()>32)throw new IllegalArgumentException("Incompatible reference frame");
            List<LearningFrame.Target> result=new ArrayList<>();
            for(LearningFrame.Target target:frame.targets)if(label.equals(target.label) && id.equals(target.viewId) && textOnly==target.textOnly)result.add(target);
            return Collections.unmodifiableList(result);
        }
    }
    public synchronized long generation(){return generation;}
    public synchronized void clear(){value=null;generation++;}
    private boolean time(long now){
        if(now<0 || now<lastSeen){clear();return false;}
        lastSeen=now;return true;
    }
    public synchronized boolean publish(RoiTemplate template,LearningFrame frame,LearningFrame.Target target,String policy,
                                        long capturedAt,long now,long expectedGeneration){
        if(expectedGeneration!=generation)return false; // A late worker must not replace a newer reference.
        if(!time(now) || template==null || frame==null || !frame.targets.contains(target) || !validPolicy(policy)
                || !LearningFrame.fresh(now,capturedAt))return false;
        value=new Snapshot(template,frame,target,policy,capturedAt);generation++;return true;
    }
    public synchronized boolean present(String policy,long now){
        if(!time(now))return false;
        if(value!=null && (!validPolicy(policy) || !value.policy.equals(policy) || !LearningFrame.fresh(now,value.capturedAt)))clear();
        return value!=null;
    }
    public synchronized Snapshot get(LearningFrame frame,String policy,long now){
        return present(policy,now) && value.context(frame)?value:null;
    }
    private static boolean validPolicy(String policy){return policy!=null && policy.matches("[0-9a-f]{64}");}
}
