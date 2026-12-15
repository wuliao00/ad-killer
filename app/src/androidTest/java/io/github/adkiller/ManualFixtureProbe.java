package io.github.adkiller;

import android.app.UiAutomation;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.data.PrivateDnsJournal;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Explicit menu/fixture clicks from instrumentation, NOT proof of automatic engine/Shizuku actions.
 * Runs within the existing default stage; no new watchdog, retry of image work or screenshot quota.
 */
final class ManualFixtureProbe {
    private static final String PKG="io.github.adkiller.fixture";
    static void run(UiSmokeInstrumentation test)throws Exception{
        android.content.SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);
        Map<String,?> before=prefs.getAll();String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        UiAutomation automation=test.getUiAutomation();
        android.accessibilityservice.AccessibilityServiceInfo info=automation.getServiceInfo();
        int originalFlags=info.flags;
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        automation.setServiceInfo(info);
        try{
            android.content.Intent launch=test.getTargetContext().getPackageManager().getLaunchIntentForPackage(PKG);
            check(launch!=null && launch.getComponent()!=null && launch.getComponent().getClassName().equals(PKG+".ManualTestActivity"),"Fixture launcher does not open safe menu");
            // External extras must not select a scene or forward flags into the manual target.
            shell(automation,"am start -W -n "+PKG+"/.ManualTestActivity --ez advancedChain true --ez secure true --ez editable true");
            await(automation,"manual_title");
            check(!exists(automation,"skip") && !exists(automation,"click_count"),"Fixture menu exposed a skip target/forwarded extras");
            click(automation,"manual_single");awaitText(automation,"click_count","fixture-click-count:0");
            click(automation,"skip");awaitText(automation,"click_count","fixture-click-count:1");
            check(!exists(automation,"skip"),"Manual single scene failed to hide clicked target");
            check(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK),"Cannot return to manual menu");
            await(automation,"manual_title");click(automation,"manual_persistent");
            awaitText(automation,"click_count","fixture-click-count:0");click(automation,"skip");
            awaitText(automation,"click_count","fixture-click-count:1");
            check(exists(automation,"skip"),"Manual persistent scene incorrectly hid target");
            check(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK),"Cannot return after persistent scene");
            await(automation,"manual_title");click(automation,"manual_chain");
            awaitText(automation,"click_count","fixture-click-count:0");
            check(!exists(automation,"skip_second"),"Manual chain exposed successor before predecessor hide");
            click(automation,"skip");awaitText(automation,"click_count","fixture-click-count:1");await(automation,"skip_second");
            click(automation,"skip_second");awaitText(automation,"click_second_count","fixture-second-count:1");await(automation,"skip_third");
            click(automation,"skip_third");awaitText(automation,"click_third_count","fixture-third-count:1");
            check(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK),"Cannot return after chain scene");
            await(automation,"manual_title");
            check(before.equals(prefs.getAll()),"Manual fixture changed production app preferences/config");
            check(Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Manual fixture changed DNS journal");
        }finally{
            shell(automation,"am force-stop "+PKG);
            info=automation.getServiceInfo();info.flags=originalFlags;automation.setServiceInfo(info);
        }
    }
    private static void shell(UiAutomation automation,String command)throws Exception{
        try(ParcelFileDescriptor descriptor=automation.executeShellCommand(command);InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(descriptor)){
            byte[] bytes=new byte[1024];int total=0,count;
            while((count=input.read(bytes))!=-1){total+=count;if(total>16384)throw new AssertionError("Unexpected fixture launch output");}
        }
    }
    private static AccessibilityNodeInfo find(UiAutomation automation,String id){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null)return null;
        try{
            if(!root.refresh())return null;
            List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/"+id);
            AccessibilityNodeInfo found=null;
            for(AccessibilityNodeInfo node:nodes){if(found==null && node.isVisibleToUser())found=node;else node.recycle();}
            return found;
        }finally{root.recycle();}
    }
    private static boolean exists(UiAutomation automation,String id){
        AccessibilityNodeInfo node=find(automation,id);if(node==null)return false;node.recycle();return true;
    }
    private static void await(UiAutomation automation,String id){
        long end=SystemClock.elapsedRealtime()+5000;
        while(SystemClock.elapsedRealtime()<end){if(exists(automation,id))return;SystemClock.sleep(40);}
        throw new AssertionError("Manual fixture node missing: "+id);
    }
    private static void awaitText(UiAutomation automation,String id,String expected){
        long end=SystemClock.elapsedRealtime()+5000;
        while(SystemClock.elapsedRealtime()<end){
            AccessibilityNodeInfo node=find(automation,id);
            if(node!=null)try{if(expected.contentEquals(node.getText()==null?"":node.getText()))return;}finally{node.recycle();}
            SystemClock.sleep(40);
        }
        throw new AssertionError("Manual fixture counter mismatch: "+id);
    }
    private static void click(UiAutomation automation,String id){
        await(automation,id);AccessibilityNodeInfo node=find(automation,id);check(node!=null,"Manual fixture click target vanished");
        try{check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Manual fixture click refused");}finally{node.recycle();}
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
