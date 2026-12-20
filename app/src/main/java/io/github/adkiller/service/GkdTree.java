package io.github.adkiller.service;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.selector.SnapshotSelectors;
import io.github.adkiller.core.ReferenceCaptureFailure;
import java.util.*;

/** Complete accessibility graph or nothing. No partial tree can satisfy negative/ancestor predicates. */
final class GkdTree implements AutoCloseable {
    final List<AccessibilityNodeInfo> nodes=new ArrayList<>();
    final List<SnapshotSelectors.Node> data=new ArrayList<>();
    final List<io.github.adkiller.core.NodeSelector.Node> legacy=new ArrayList<>();
    private static final class Pending {
        final AccessibilityNodeInfo node;final int parent,depth;
        Pending(AccessibilityNodeInfo node,int parent,int depth){this.node=node;this.parent=parent;this.depth=depth;}
    }
    static GkdTree capture(AccessibilityNodeInfo root,String pkg,boolean ordered) {
        GkdTree tree=new GkdTree();ArrayDeque<Pending> queue=new ArrayDeque<>();
        queue.add(new Pending(AccessibilityNodeInfo.obtain(root),-1,0));
        long started=SystemClock.elapsedRealtime();int chars=0;
        Set<AccessibilityNodeInfo> seen=new HashSet<>();
        try{
            while(!queue.isEmpty()){
                Pending p=queue.removeFirst();AccessibilityNodeInfo node=p.node;tree.nodes.add(node);
                if(tree.nodes.size()>300 || p.depth>32)throw new IllegalArgumentException("Unsafe or incomplete reference tree");
                // Same short-circuit order and original single clock observation. Keep it only on refusal.
                long elapsed=SystemClock.elapsedRealtime()-started;
                if(elapsed>120)throw ReferenceCaptureFailure.time(elapsed);
                if(!node.refresh() || node.getWindowId()!=root.getWindowId() || node.getPackageName()==null
                        || !pkg.contentEquals(node.getPackageName()) || !seen.add(node))
                    throw new IllegalArgumentException("Unsafe or incomplete reference tree");
                if(node.isEditable() || node.isPassword() || node.getInputType()!=0)throw ReferenceCaptureFailure.input();
                Map<String,Object> a=new HashMap<>();
                a.put("id",text(node.getViewIdResourceName()));String id=(String)a.get("id");
                a.put("vid",id==null || !id.startsWith(pkg+":id/")?null:id.substring(pkg.length()+4));
                a.put("name",text(node.getClassName()));a.put("text",text(node.getText()));a.put("desc",text(node.getContentDescription()));
                a.put("clickable",node.isClickable());a.put("focusable",node.isFocusable());a.put("checkable",node.isCheckable());
                a.put("checked",node.isChecked());a.put("editable",node.isEditable());a.put("longClickable",node.isLongClickable());a.put("visibleToUser",node.isVisibleToUser());
                Rect r=new Rect();node.getBoundsInScreen(r);a.put("left",r.left);a.put("top",r.top);a.put("right",r.right);a.put("bottom",r.bottom);
                a.put("width",r.width());a.put("height",r.height());
                for(Object value:a.values())if(value instanceof String)chars+=((String)value).length();
                if(chars>65536 || a.get("name")==null)throw new IllegalArgumentException("Reference tree text budget");
                int index=tree.data.size();tree.data.add(new SnapshotSelectors.Node(p.parent,a));
                int count=node.getChildCount();
                if(ordered){
                    io.github.adkiller.core.NodeSelector.Node old=new io.github.adkiller.core.NodeSelector.Node();
                    old.id=(String)a.get("id");old.name=(String)a.get("name");old.text=(String)a.get("text");old.desc=(String)a.get("desc");
                    old.width=r.width();old.height=r.height();old.childCount=count;old.clickable=(Boolean)a.get("clickable");old.visible=(Boolean)a.get("visibleToUser");
                    tree.legacy.add(old);
                }
                if(count>300 || tree.nodes.size()+queue.size()+count>300)throw new IllegalArgumentException("Reference node budget");
                for(int i=0;i<count;i++){
                    AccessibilityNodeInfo child=node.getChild(i);if(child==null)throw new IllegalArgumentException("Missing child");
                    queue.addLast(new Pending(child,index,p.depth+1));
                }
            }
            long elapsed=SystemClock.elapsedRealtime()-started;
            if(elapsed>120)throw ReferenceCaptureFailure.time(elapsed);
            return tree;
        }catch(RuntimeException | Error failure){tree.close();throw failure;}
        finally{while(!queue.isEmpty())queue.removeFirst().node.recycle();}
    }
    private static String text(CharSequence value){
        if(value==null)return null;if(value.length()>1024)throw new IllegalArgumentException("Reference text budget");return value.toString();
    }
    private SnapshotSelectors.SnapshotIndex evaluationIndex;
    SnapshotSelectors.SnapshotIndex evaluationIndex(){
        if(evaluationIndex==null)evaluationIndex=SnapshotSelectors.SnapshotIndex.of(data);
        return evaluationIndex;
    }
    @Override public void close(){for(AccessibilityNodeInfo node:nodes)node.recycle();nodes.clear();data.clear();legacy.clear();}
    // The shared index only memoizes immutable snapshot validation; it never authorizes a click.
}
