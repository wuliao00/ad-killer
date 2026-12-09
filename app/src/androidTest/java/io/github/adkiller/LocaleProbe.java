package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.os.Build;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import io.github.adkiller.core.*;
import io.github.adkiller.data.*;
import io.github.adkiller.ui.*;
import java.util.Map;
import java.util.Objects;

/** Actual API26 local-context / API33+ platform app-locale changes, not merely synthetic Resources. */
final class LocaleProbe {
    static void run(UiSmokeInstrumentation test)throws Exception{
        UiLanguage original=AppLanguage.choice(test.getTargetContext());
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);
        Map<String,?> originalPreferences=prefs.getAll();
        String dnsRecord=new PrivateDnsJournal(test.getTargetContext()).read();
        try{
            // A previous disclosure or corrupt typed value must not grant the new close geometry.
            Store migration=new Store(test.getTargetContext());
            check(prefs.edit().putBoolean("consent_v2",true).remove("consent_v3").commit(),"Cannot seed old consent");
            check(!migration.consented(),"Old consent silently enabled v3 scope");
            check(prefs.edit().putString("consent_v3","true").commit(),"Cannot seed invalid consent");
            check(!migration.consented(),"Invalid consent type granted authorization");
            for(UiLanguage language:new UiLanguage[]{UiLanguage.CHINESE,UiLanguage.ENGLISH,UiLanguage.JAPANESE,UiLanguage.SYSTEM}){
                Store store=new Store(test.getTargetContext());Config fixture=new Config();fixture.master=true;
                fixture.enabledApps.add("com.example.video");fixture.whitelist.add("com.example.safe");
                fixture.rules.add(new Rule("locale-fixed","com.example.video","跳过广告","com.example.video:id/skip",false));
                check(prefs.edit().remove("consent_v3").commit(),"Could not initialize consent fixture");
                store.save(fixture);String before=prefs.getString("config",null);long revision=store.load().localRevision;
                boolean consent=store.consented();
                onMain(test,()->AppLanguage.select(test.getTargetContext(),language));
                awaitChoice(test,language);
                Activity main=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
                try{
                    test.waitForIdleSync();
                    onMain(test,()->{
                        assertActivityLocale(test,main,language);
                        check(main.findViewById(R.id.master_toggle).getContentDescription().equals(main.getString(R.string.home_toggle_accessibility)),"Unlocalized toggle description");
                        check(contains(main.getWindow().getDecorView(),main.getString(R.string.nav_home)),"Localized navigation missing");
                        check(contains(main.getWindow().getDecorView(),main.getString(R.string.home_toggle)),"Localized overview missing");
                        check(contains(main.getWindow().getDecorView(),main.getString(R.string.home_subtitle)),"Localized overview heading ignored");
                        check(main.getString(R.string.learn_coordinates,875,130,.875,.065).contains("875"),"Broken coordinate format");
                        if(language==UiLanguage.ENGLISH)check(main.getString(R.string.home_toggle).equals("Auto-skip"),"English did not apply to Activity");
                        if(language==UiLanguage.JAPANESE)check(main.getString(R.string.home_toggle).equals("自動スキップ"),"Japanese did not apply to Activity");
                        if(language==UiLanguage.CHINESE)check(main.getString(R.string.home_toggle).equals("自动跳过"),"Chinese did not apply to Activity");
                    });
                    check(Objects.equals(before,prefs.getString("config",null)) && revision==store.load().localRevision,"Language mutated automation config/revision");
                    check(consent==store.consented(),"Language changed disclosure consent");
                    check(Objects.equals(dnsRecord,new PrivateDnsJournal(test.getTargetContext()).read()),"Language changed DNS recovery record");
                    exerciseConsent(test,main,store);
                    exercisePages(test,main,store);
                    exerciseSettingsPanels(test,main,store);
                    exercisePackageChoices(test,main,store);
                    exerciseRuleEditor(test,main,store);
                    exerciseToolPanels(test,main);
                    ComponentMetricsProbe.run(test,main);
                    ScanMetricsProbe.run(test,main);
                    DeviceDiagnosticsProbe.run(test,main);
                    QuickStartProbe.run(test,main);
                    BulkStartProbe.run(test,main);
                    LearningStatusProbe.run(test,main);
                    StatusHistoryProbe.run(test,main);
                    exerciseNotificationUi(test,main);
                    ImportReportProbe.run(test,main);
                    exerciseSourceSharingDetails(test,main);
                    exerciseAdvancedConsent(test,main,store);
                    exerciseImportConfirmations(test,main,store);
                }finally{onMain(test,main::finish);test.waitForIdleSync();}
                // Resource localization cannot translate or enable the saved Chinese matching literal.
                test.exerciseLearningPreview();
            }
        }finally{
            // Restore fixture preferences even when restoring/verifying the platform locale fails.
            try{
                onMain(test,()->AppLanguage.select(test.getTargetContext(),original));awaitChoice(test,original);
                Activity restored=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
                try{test.waitForIdleSync();onMain(test,()->assertActivityLocale(test,restored,original));}
                finally{onMain(test,restored::finish);test.waitForIdleSync();}
            }finally{
                onMain(test,io.github.adkiller.learning.LearningBuffer::clear);
                SharedPreferences.Editor restore=prefs.edit().clear();
                for(Map.Entry<String,?> entry:originalPreferences.entrySet()){
                    Object value=entry.getValue();String key=entry.getKey();
                    if(value instanceof String)restore.putString(key,(String)value);else if(value instanceof Boolean)restore.putBoolean(key,(Boolean)value);
                    else if(value instanceof Long)restore.putLong(key,(Long)value);else if(value instanceof Integer)restore.putInt(key,(Integer)value);
                    else if(value instanceof Float)restore.putFloat(key,(Float)value);else throw new AssertionError("Unknown test preference type");
                }
                check(restore.commit(),"Could not restore test preferences");
            }
        }
    }
    private static void exerciseConsent(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("consentDialog",Runnable.class);
        method.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger continued=new java.util.concurrent.atomic.AtomicInteger();
        // This callback intentionally does not open Settings or enable an engine.
        Runnable next=()->continued.incrementAndGet();
        AlertDialog[] current=new AlertDialog[1];
        try{
            for(int operation=0;operation<3;operation++){
                onMain(test,()->{
                    try{current[0]=(AlertDialog)method.invoke(activity,next);}
                    catch(ReflectiveOperationException error){throw new AssertionError(error);}
                });
                test.waitForIdleSync();
                final int choice=operation;
                onMain(test,()->{
                    AlertDialog dialog=current[0];
                    TextView message=dialog.findViewById(android.R.id.message);
                    check(message!=null && message.getText().toString().equals(activity.getString(R.string.consent_body)),"Consent disclosure missing or not localized");
                    check(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString().equals(activity.getString(R.string.consent_decline)),"Decline label not localized");
                    check(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.consent_accept)),"Agreement label not localized");
                    if(choice==0)dialog.cancel();
                    else dialog.getButton(choice==1?AlertDialog.BUTTON_NEGATIVE:AlertDialog.BUTTON_POSITIVE).performClick();
                });
                test.waitForIdleSync();
                check(store.consented()==(operation==2),"Dismissal/decline granted consent or explicit agreement failed");
                check(continued.get()==(operation==2?1:0),"Unexpected consent continuation");
                if(operation>0)check(!store.load().master,"Consent interaction enabled automation");
                Config config=store.load();
                check(config.enabledApps.contains("com.example.video") && config.whitelist.contains("com.example.safe")
                        && config.rules.size()==1 && config.rules.get(0).label.equals("跳过广告") && !config.rules.get(0).enabled,
                        "Consent interaction changed app scope or matching literal");
            }
        }finally{onMain(test,()->{if(current[0]!=null)current[0].dismiss();});}
    }
    private static void exercisePages(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        String before=store.load().toJson().toString();long revision=store.load().localRevision;
        int[] tabs={R.id.nav_apps,R.id.nav_rules,R.id.nav_settings};
        int[][] texts={{R.string.apps_title,R.string.apps_default,R.string.apps_add},
                {R.string.rules_title,R.string.rules_builtin,R.string.rules_matching_scope},
                {R.string.settings_title,R.string.settings_history,R.string.settings_dns_hint}};
        for(int page=0;page<tabs.length;page++){
            final int index=page;
            onMain(test,()->activity.findViewById(tabs[index]).performClick());test.waitForIdleSync();
            onMain(test,()->{
                for(int text:texts[index])check(contains(activity.getWindow().getDecorView(),activity.getString(text)),"Page resource missing: "+activity.getResources().getResourceEntryName(text));
                if(index==1)check(contains(activity.getWindow().getDecorView(),"跳过广告"),"Rules page translated original rule data");
                if(index==0)check(activity.getString(R.string.apps_description,"原始应用名","state").contains("原始应用名"),"App label was translated");
                check(activity.getString(R.string.rules_count,7).contains("7"),"Broken rule count format");
            });
            check(before.equals(store.load().toJson().toString()) && revision==store.load().localRevision,"Navigation mutated configuration");
        }
    }
    private static AlertDialog open(UiSmokeInstrumentation test,Activity activity,String name,Class<?>[] types,Object... arguments)throws Exception{
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod(name,types);method.setAccessible(true);
        AlertDialog[] result=new AlertDialog[1];
        onMain(test,()->{
            try{result[0]=(AlertDialog)method.invoke(activity,arguments);}
            catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
        });
        test.waitForIdleSync();return result[0];
    }
    private static void exerciseSettingsPanels(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        String dnsRecord=new PrivateDnsJournal(test.getTargetContext()).read();
        String[] panels={"shizukuDialog","appearanceDialog","residencyDialog","historyDialog","resetDialog"};
        int[] content={R.string.shizuku_body,R.string.appearance_system,R.string.residency_notification_hint,R.string.history_empty,
                dnsRecord==null?R.string.reset_body:R.string.reset_dns_body};
        for(int i=0;i<panels.length;i++){
            AlertDialog dialog=open(test,activity,panels[i],new Class<?>[]{});final int index=i;
            try{
                onMain(test,()->{
                    check(containsSubstring(dialog.getWindow().getDecorView(),activity.getString(content[index])),"Settings disclosure missing or not localized: "+panels[index]);
                    if(index==0){
                        check(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.shizuku_authorize)),"Shizuku authorization button not localized");
                        // Never press authorization or engine-selection buttons in this UI-only test.
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
                    }else dialog.cancel();
                });test.waitForIdleSync();
                check(before.equals(prefs.getAll()),"Opening/canceling settings changed local state: "+panels[i]);
                check(Objects.equals(dnsRecord,new PrivateDnsJournal(test.getTargetContext()).read()),"Settings changed DNS recovery record");
            }finally{onMain(test,dialog::dismiss);}
        }
    }
    private static void exercisePackageChoices(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        Config before=store.load();boolean consent=store.consented();
        try{
            for(int choice:new int[]{2,1,0}){
                final int selected=choice;
                AlertDialog dialog=open(test,activity,"packageDialog",new Class<?>[]{String.class,String.class},"com.example.video","原始应用名");
                try{
                    onMain(test,()->{
                        android.widget.ListView list=dialog.getListView();
                        int[] options={R.string.apps_ignore,R.string.apps_enable,R.string.apps_allow};
                        for(int i=0;i<options.length;i++)check(list.getAdapter().getItem(i).toString().equals(activity.getString(options[i])),"App-scope option not localized");
                        list.performItemClick(list.getChildAt(selected),selected,selected);
                    });
                    test.waitForIdleSync();Config changed=store.load();
                    check(changed.enabledApps.contains("com.example.video")== (choice==1),"Wrong enable choice");
                    check(changed.whitelist.contains("com.example.video")== (choice==2),"Allowlist did not override enable choice");
                    check(changed.whitelist.contains("com.example.safe") && changed.rules.get(0).label.equals("跳过广告") && !changed.rules.get(0).enabled,"Scope choice changed unrelated data");
                    check(!changed.master && consent==store.consented(),"Scope choice enabled engine or changed consent");
                }finally{onMain(test,dialog::dismiss);}
            }
        }finally{store.save(before);}
    }
    private static void exerciseRuleEditor(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        Rule original=store.load().rules.get(0);String before=store.load().toJson().toString();long revision=store.load().localRevision;
        AlertDialog dialog=open(test,activity,"ruleEditor",new Class<?>[]{Rule.class},original);
        try{
            onMain(test,()->{
                android.widget.EditText pkg=dialog.findViewById(R.id.rule_package),label=dialog.findViewById(R.id.rule_text),id=dialog.findViewById(R.id.rule_view_id);
                check(pkg.getText().toString().equals(original.packageName) && label.getText().toString().equals("跳过广告") && id.getText().toString().equals(original.viewId),"Editor translated persisted matcher fields");
                check(pkg.getHint().toString().equals(activity.getString(R.string.rule_package_hint)),"Editor hint not localized");
                pkg.setText("*");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                check(dialog.isShowing() && pkg.getError().toString().equals(activity.getString(R.string.rule_error_package)),"Invalid package not rejected with localized error");
                pkg.setText(original.packageName);label.setText("支付");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                check(dialog.isShowing() && label.getError().toString().equals(activity.getString(R.string.rule_error_text)),"Sensitive action not rejected with localized error");
                label.setText(original.label);id.setText("com.example.other:id/skip");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                check(dialog.isShowing() && id.getError().toString().equals(activity.getString(R.string.rule_error_id)),"Cross-package view ID not rejected with localized error");
            });
            check(before.equals(store.load().toJson().toString()) && revision==store.load().localRevision,"Invalid editor input mutated configuration");
            onMain(test,()->{
                android.widget.EditText label=dialog.findViewById(R.id.rule_text),id=dialog.findViewById(R.id.rule_view_id);
                label.setText("  "+original.label+"  ");id.setText(original.viewId);dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                check(!dialog.isShowing(),"Valid rule edit was not saved");
            });test.waitForIdleSync();
            check(before.equals(store.load().toJson().toString()),"Saving unchanged disabled rule altered literals, flags or app scope");
        }finally{onMain(test,dialog::dismiss);}
    }
    private static void exerciseToolPanels(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        String dnsRecord=new PrivateDnsJournal(test.getTargetContext()).read();
        String[] panels={"transferDialog","videoDialog","videoAppsDialog","subscriptionDialog","selectorDiagnosticDialog","learningDialog","toolsDialog","licensesDialog","researchDialog"};
        int[] content={R.string.transfer_import,R.string.video_limits,R.string.video_confirm_pause,R.string.subscription_notice,
                R.string.selector_notice,R.string.learning_capture_notice,R.string.tools_incomplete,R.string.license_project,R.string.research_gkd};
        for(int i=0;i<panels.length;i++){
            AlertDialog dialog=open(test,activity,panels[i],new Class<?>[]{});final int index=i;
            try{
                onMain(test,()->{
                    check(dialog!=null,"Tool dialog missing: "+panels[index]);
                    // List rows may be virtualized; use adapter data, never depend on a visible scroll position.
                    android.widget.ListView list=dialog.getListView();
                    boolean found=containsSubstring(dialog.getWindow().getDecorView(),activity.getString(content[index]));
                    if(list!=null)for(int row=0;row<list.getAdapter().getCount();row++)found|=list.getAdapter().getItem(row).toString().contains(activity.getString(content[index]));
                    check(found,"Tool disclosure missing or not localized: "+panels[index]);
                    if(index==2)check(list!=null && list.getAdapter().getItem(0).toString().equals("com.example.video"),"Video app package was translated");
                    if(index==7){
                        boolean runtimeNotice=false,weightNotice=false;
                        check(list!=null,"License menu missing");
                        for(int row=0;row<list.getAdapter().getCount();row++){
                            String label=list.getAdapter().getItem(row).toString();
                            runtimeNotice|=label.equals(activity.getString(R.string.license_ort_notices));
                            weightNotice|=label.equals(activity.getString(R.string.license_ocr_attribution));
                        }
                        check(runtimeNotice && weightNotice,"Runtime/weight notices were not localized");
                    }
                    // No picker/browser launch, screenshot arm, Back, selector submission or tool-data clearing.
                    dialog.cancel();
                });test.waitForIdleSync();
                check(before.equals(prefs.getAll()),"Opening/canceling tools changed private preferences: "+panels[i]);
                check(Objects.equals(dnsRecord,new PrivateDnsJournal(test.getTargetContext()).read()),"Tools changed DNS recovery record");
            }finally{if(dialog!=null)onMain(test,dialog::dismiss);}
        }
    }
    private static void exerciseNotificationUi(UiSmokeInstrumentation test,Activity activity){
        Map<String,?> before=test.getTargetContext().getSharedPreferences("local",0).getAll();
        onMain(test,()->{
            // On API26 this deliberately starts from the unwrapped base, as Services do.
            // API33+ uses the foreground app's framework locale, not a stale test-only Context.
            android.content.Context owner=Build.VERSION.SDK_INT<33?test.getTargetContext():activity;
            android.app.Notification ordinary=NotificationUi.ordinary(owner,false);
            android.app.Notification exit=NotificationUi.ordinary(owner,true);
            android.app.Notification privileged=NotificationUi.privileged(owner,EngineStatus.RUNNING.diagnostic,true);
            check(ordinary.getChannelId().equals("service") && privileged.getChannelId().equals("privileged"),"Notification channel identity changed");
            check(ordinary.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString().equals(activity.getString(R.string.notification_accessibility)),"Ordinary title not localized");
            check(ordinary.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().equals(activity.getString(R.string.notification_scope)),"Ordinary notification scope not localized");
            check(privileged.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString().equals(activity.getString(R.string.notification_privileged)),"Privileged title not localized");
            check(privileged.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().equals(activity.getString(R.string.engine_status_running)),"Privileged status display not localized");
            android.app.Notification unknown=NotificationUi.privileged(owner,"原始 IPC 状态",false);
            check(unknown.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().equals(activity.getString(R.string.engine_status_unknown)),"Unknown diagnostic exposed as a known state");
            check(ordinary.actions.length==1 && exit.actions.length==2 && privileged.actions.length==2,"Manual exit notification gate changed");
            for(android.app.Notification notification:new android.app.Notification[]{ordinary,exit,privileged}){
                check(notification.contentIntent!=null && notification.getSmallIcon()!=null,"Notification management/icon missing");
                check((notification.flags & android.app.Notification.FLAG_ONGOING_EVENT)!=0,"Ongoing notification flag missing");
                check(notification.actions[0].title.toString().equals(activity.getString(R.string.notification_pause)),"Pause action not localized");
                for(android.app.Notification.Action action:notification.actions){
                    check(action.actionIntent.getCreatorUid()==android.os.Process.myUid(),"Foreign notification PendingIntent owner");
                    if(Build.VERSION.SDK_INT>=31)check(action.actionIntent.isImmutable(),"Mutable action PendingIntent");
                }
                if(notification.actions.length==2)check(notification.actions[1].title.toString().equals(activity.getString(R.string.notification_exit)),"Exit action not localized");
            }
            // Build only: never post a notification, send a PendingIntent, start/bind a service or execute Back.
        });
        check(before.equals(test.getTargetContext().getSharedPreferences("local",0).getAll()),"Notification UI builder changed private state");
    }
    private static void exerciseAdvancedConsent(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        Config before=store.load();String baseline=before.toJson().toString();long revision=before.localRevision;
        String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        AlertDialog disclosure=open(test,activity,"advancedDialog",new Class<?>[]{});
        try{onMain(test,()->{check(containsSubstring(disclosure.getWindow().getDecorView(),activity.getString(R.string.advanced_body)),"Missing localized advanced limits");disclosure.cancel();});}
        finally{onMain(test,disclosure::dismiss);}
        check(baseline.equals(store.load().toJson().toString()) && revision==store.load().localRevision,"Viewing advanced disclosure authorized automation");
        AlertDialog selection=open(test,activity,"advancedAppsDialog",new Class<?>[]{});
        try{onMain(test,()->{
            android.widget.ListView list=selection.getListView();
            check(list!=null && list.getAdapter().getCount()==1 && "com.example.video".equals(list.getAdapter().getItem(0)),"Advanced selection included unselected or allowlisted apps");
            list.performItemClick(list.getChildAt(0),0,0);selection.cancel();
        });test.waitForIdleSync();}
        finally{onMain(test,selection::dismiss);}
        check(baseline.equals(store.load().toJson().toString()) && revision==store.load().localRevision,"Canceling advanced app choices changed authorization");
        String[] packages={"com.example.video","com.example.safe","com.example.unselected"};boolean[] selected={true,true,true};
        try{
            for(boolean accept:new boolean[]{false,true}){
                AlertDialog dialog=open(test,activity,"confirmAdvancedApps",new Class<?>[]{String[].class,boolean[].class},packages,selected);
                try{onMain(test,()->{
                    check(containsSubstring(dialog.getWindow().getDecorView(),activity.getString(R.string.advanced_body)),"Advanced second confirmation not localized");
                    if(accept)dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();else dialog.cancel();
                });test.waitForIdleSync();}
                finally{onMain(test,dialog::dismiss);}
                Config actual=store.load();
                if(!accept)check(baseline.equals(actual.toJson().toString()) && revision==actual.localRevision,"Canceling advanced confirmation changed authorization");
                else{
                    check(!actual.master && actual.advancedApps.equals(java.util.Collections.singleton("com.example.video")),"Advanced confirmation enabled automation or widened app scope");
                    check(actual.enabledApps.equals(before.enabledApps) && actual.whitelist.equals(before.whitelist) && actual.rules.get(0).label.equals(before.rules.get(0).label),"Advanced authorization changed rules or app allowlist");
                }
            }
            AlertDialog revoke=open(test,activity,"packageDialog",new Class<?>[]{String.class,String.class},"com.example.video","original app label");
            try{onMain(test,()->revoke.getListView().performItemClick(revoke.getListView().getChildAt(2),2,2));test.waitForIdleSync();}
            finally{onMain(test,revoke::dismiss);}
            check(store.load().advancedApps.isEmpty() && store.load().whitelist.contains("com.example.video"),"Whitelist did not revoke advanced authorization");
            check(Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Advanced consent changed DNS recovery");
        }finally{store.save(before);}
    }
    private static void exerciseSourceSharingDetails(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        String source="{apps:[{id:'com.example.video',groups:[{activityIds:['.Player'],versionCode:{minimum:1234567,maximum:2345678},versionNames:['原文 v1'],order:-5,matchRoot:true,rules:["
                +"{key:0,matches:\"[text='跳过广告']\",actionMaximumKey:1},{key:1,matches:\"[text='跳过广告']\",actionMaximumKey:0,preKeys:[0]}]}]}]}";
        for(boolean pattern:new boolean[]{false,true}){
            String document=pattern?source.replace("versionNames:['原文 v1']","versionName:{pattern:'原文 v.*',include:['原文 v1']}"):source;
            RuleImport.Report report=RuleImport.parseForApps(document,java.util.Collections.emptyList(),null,io.github.adkiller.selector.SnapshotSelectors::validate);
            check(report.rules.size()==2,"Source-order detail fixture rejected");Rule rule=report.rules.get(0);
            check(!rule.enabled && rule.gkd.sharing.sourceOrdered,"Source-order detail enabled or lost new schema");
            AlertDialog dialog=open(test,activity,"ruleEditor",new Class<?>[]{Rule.class},rule);
            try{onMain(test,()->{
                View view=dialog.getWindow().getDecorView();
                check(containsSubstring(view,activity.getString(R.string.rules_sharing_source_hint)),"Missing localized source-order/all-enabled/safety disclosure");
                check(containsSubstring(view,activity.getString(R.string.rules_order_hint,-5)),"Source-order metadata lost static order disclosure");
                check(containsSubstring(view,activity.getString(R.string.rules_match_root_true_hint)),"Source-order metadata lost query-start disclosure");
                check(containsSubstring(view,"跳过广告"),"Source-order detail translated selector data");
                check(containsSubstring(view,activity.getString(pattern?R.string.rules_version_pattern_hint:R.string.rules_version_name_hint)),"Missing localized version-name disclosure");
                check(containsSubstring(view,"原文 v1"),"Version-name detail changed source metadata");
                if(pattern)check(containsSubstring(view,"原文 v.*") && rule.gkd.versionName.patternSchema,"Pattern source/schema lost or translated");
                check(containsSubstring(view,activity.getString(R.string.rules_version_code_hint)),"Missing localized modern version-code disclosure");
                check(containsSubstring(view,activity.getString(R.string.rules_activity_prefix_hint)),"Missing localized v12 Activity scope disclosure");
                check(rule.gkd.activityScope!=null && containsSubstring(view,".Player"),"Activity scope source metadata lost or translated");
                check(rule.gkd.prerequisites!=null && containsSubstring(view,activity.getString(R.string.rules_prerequisites_hint)),"Missing localized v13 prerequisite disclosure");
                check(containsSubstring(view,"preKeys"),"Prerequisite source metadata lost or translated");
                check(containsSubstring(view,"1234567") && containsSubstring(view,"2345678"),"Version-code detail changed original integer bounds");
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            });}finally{onMain(test,dialog::dismiss);}
            check(before.equals(prefs.getAll()) && Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Reading source-order detail mutated private preferences or DNS recovery");
        }
    }
    private static void exerciseImportConfirmations(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);
        Config originalConfig=store.load();Config authorizedConfig=store.load();
        authorizedConfig.advancedApps.add("com.example.video");store.save(authorizedConfig);
        Config before=store.load();String original=before.toJson().toString();long revision=before.localRevision;
        String dnsRecord=new PrivateDnsJournal(test.getTargetContext()).read();
        Object previousReport=prefs.getAll().get("lastImportReport");
        Map<String,Object> unaffected=new java.util.HashMap<>(prefs.getAll());
        for(String key:new String[]{"config","configVersion","lastImportReport"})unaffected.remove(key);
        // Parse a real, synthetic GKD document, not a manually assembled success report.
        String source="{name:'原始来源',version:1,apps:[{id:'com.example.video',groups:[{key:1,order:-7,matchRoot:true,rules:[\"[text='跳过广告']\"]}]}]}";
        RuleImport.Report report=RuleImport.parseForApps(source,java.util.Collections.singleton("com.example.video"),
                java.util.Collections.singleton("com.example.video"),io.github.adkiller.selector.SnapshotSelectors::validate);
        check(report.rules.size()==1,"Synthetic GKD import fixture did not convert exactly one rule");
        try{
            for(boolean accept:new boolean[]{false,true}){
                AlertDialog dialog=open(test,activity,"confirmExternalImport",new Class<?>[]{RuleImport.Report.class},report);
                try{
                    onMain(test,()->{
                        View view=dialog.getWindow().getDecorView();
                        check(containsSubstring(view,activity.getString(R.string.import_report_limits)),"External import limits not localized");
                        check(containsSubstring(view,activity.getString(R.string.report_notice)),"External import summary not localized");
                        check(containsSubstring(view,"原始来源"),"Report source data was translated");
                        check(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.import_append)),"Import confirmation not localized");
                        if(accept)dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();else dialog.cancel();
                    });test.waitForIdleSync();
                    Config actual=store.load();
                    if(!accept)check(original.equals(actual.toJson().toString()) && revision==actual.localRevision,"Canceling external import changed rules/config");
                    else{
                        check(!actual.master && actual.advancedApps.isEmpty() && actual.rules.size()==before.rules.size()+1,"External import failed to append disabled rule, pause or revoke advanced authorization");
                        Rule appended=actual.rules.get(actual.rules.size()-1),expected=report.rules.get(0);
                        check(!appended.enabled && appended.label.equals(expected.label) && appended.viewId.equals(expected.viewId)
                                && appended.gkd!=null && appended.gkd.expression().equals(expected.gkd.expression()),"Imported matcher was translated, enabled or broadened");
                        check(actual.enabledApps.equals(before.enabledApps) && actual.whitelist.equals(before.whitelist),"External import widened app scope");
                        check(appended.gkd.order!=null && appended.gkd.order.value==-7,"Import dropped static order");
                        check(appended.gkd.queryScope!=null && appended.gkd.queryScope.matchRoot,"Import dropped query-start metadata");
                        String detailBefore=actual.toJson().toString();long detailRevision=actual.localRevision;
                        AlertDialog detail=open(test,activity,"ruleEditor",new Class<?>[]{Rule.class},appended);
                        try{
                            onMain(test,()->{
                                check(containsSubstring(detail.getWindow().getDecorView(),activity.getString(R.string.rules_order_hint,-7)),"Read-only order disclosure not localized");
                                check(containsSubstring(detail.getWindow().getDecorView(),activity.getString(R.string.rules_match_root_true_hint)),"Query-start disclosure not localized");
                                check(containsSubstring(detail.getWindow().getDecorView(),"跳过广告"),"Order detail translated selector data");
                                detail.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
                            });test.waitForIdleSync();
                            check(detailBefore.equals(store.load().toJson().toString()) && detailRevision==store.load().localRevision,"Reading ordered rule mutated configuration");
                        }finally{onMain(test,detail::dismiss);}

                    }
                }finally{onMain(test,dialog::dismiss);}
            }
            store.save(before);
            Config incoming=Config.fromJson(original);incoming.master=true;incoming.privileged=true;incoming.manualExit=true;
            incoming.biliPause=true;incoming.logging=true;incoming.videoApps.add("com.example.video");incoming.advancedApps.add("com.example.video");
            Config sanitized=Config.fromImport(incoming.toJson().toString());
            String baseline=store.load().toJson().toString();long baselineRevision=store.load().localRevision;
            for(boolean accept:new boolean[]{false,true}){
                AlertDialog dialog=open(test,activity,"confirmImport",new Class<?>[]{Config.class},sanitized);
                try{
                    onMain(test,()->{
                        check(containsSubstring(dialog.getWindow().getDecorView(),activity.getString(R.string.transfer_replace_notice,
                                sanitized.rules.size(),sanitized.enabledApps.size(),sanitized.whitelist.size())),"Native import disclosure/format missing");
                        if(accept)dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();else dialog.cancel();
                    });test.waitForIdleSync();
                    Config actual=store.load();
                    if(!accept)check(baseline.equals(actual.toJson().toString()) && baselineRevision==actual.localRevision,"Canceling native import changed config");
                    else{
                        check(actual.toJson().toString().equals(sanitized.toJson().toString()),"Native import changed original rule data");
                        check(!actual.master && !actual.privileged && !actual.manualExit && !actual.biliPause && !actual.logging && actual.videoApps.isEmpty() && actual.advancedApps.isEmpty(),"Native import activated a gated scenario");
                    }
                }finally{onMain(test,dialog::dismiss);}
            }
            check(Objects.equals(dnsRecord,new PrivateDnsJournal(test.getTargetContext()).read()),"Rule import changed DNS recovery record");
            Map<String,Object> after=new java.util.HashMap<>(prefs.getAll());
            for(String key:new String[]{"config","configVersion","lastImportReport"})after.remove(key);
            check(unaffected.equals(after),"Rule import changed history, counts, consent or unrelated preferences");
        }finally{
            store.save(originalConfig);
            // A report preview intentionally records bounded metadata. Do not persist this synthetic fixture.
            SharedPreferences.Editor restore=prefs.edit();
            if(previousReport==null)restore.remove("lastImportReport");
            else restore.putString("lastImportReport",(String)previousReport);
            check(restore.commit(),"Cannot restore pre-test import report");
        }
    }
    private static void onMain(UiSmokeInstrumentation test,Runnable action){
        // Instrumentation.runOnMainSync does not forward unchecked failures to its caller.
        // Report an assertion on the instrumentation thread, so finally can restore fixtures/locales.
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        test.runOnMainSync(()->{try{action.run();}catch(Throwable error){failure.set(error);}});
        if(failure.get()!=null)throw new AssertionError(failure.get());
    }
    private static String expectedLanguage(UiSmokeInstrumentation test,UiLanguage language){
        // Resources.getSystem() is process-local and is not authoritative for device preferences on API33+.
        return language==UiLanguage.SYSTEM?(Build.VERSION.SDK_INT>=33
                ?test.getTargetContext().getSystemService(LocaleManager.class).getSystemLocales().get(0).getLanguage()
                :Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage())
                :java.util.Locale.forLanguageTag(language.tag).getLanguage();
    }
    private static void assertActivityLocale(UiSmokeInstrumentation test,Activity activity,UiLanguage language){
        String expected=expectedLanguage(test,language);
        String actual=activity.getResources().getConfiguration().getLocales().get(0).getLanguage();
        check(expected.equals(actual),"Activity locale mismatch: "+language+", expected="+expected+", actual="+actual);
    }
    private static void awaitChoice(UiSmokeInstrumentation test,UiLanguage language){
        // LocaleManager updates stopped app Activities on next launch. Instrumentation's target Context
        // can retain a stale Configuration; waiting for it before launching falsely times out.
        // Verify the stored request here, then assert effective resources on every launched Activity.
        long until=SystemClock.elapsedRealtime()+8000;
        while(SystemClock.elapsedRealtime()<until){
            test.waitForIdleSync();
            if(AppLanguage.choice(test.getTargetContext())==language)return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Application locale request timed out: "+language);
    }
    private static boolean containsSubstring(View view,String text){
        if(view instanceof TextView && ((TextView)view).getText().toString().contains(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(containsSubstring(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private static boolean contains(View view,String text){
        if(view instanceof TextView && ((TextView)view).getText().toString().equals(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(contains(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
}
