package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Also executable without JUnit: java ... io.github.adkiller.core.SafetyChecks. */
public final class SafetyChecks {
    private static int assertions;
    private static final String PKG = "com.example.reader";
    private static final String OWN = "io.github.adkiller";
    private static void check(boolean condition, String name) {
        assertions++;
        if (!condition) throw new AssertionError(name);
    }
    private interface Throwing { void run() throws Exception; }
    private static void rejects(Throwing action, String name) {
        boolean rejected = false;
        try { action.run(); } catch (Exception expected) { rejected = true; }
        check(rejected, name);
    }
    private static Set<String> set(String... values) { return new HashSet<>(Arrays.asList(values)); }

    public static void labels() {
        for (String label : new String[]{"跳过", "跳过广告", "跳过 5", "跳过广告(3秒)", "跳过（5）", "Skip", "Skip ad", "Skip ad 5s", "  跳过  "}) {
            check(Policy.builtInMatches(label), "accept exact skip: " + label);
        }
        for (String label : new String[]{"跳过并下载", "点击跳过", "不可跳过", "跳过广告立即购买", "skip ahead", "跳过1000", "跳过-5", "", "跳过\n购买", "跳过.*"}) {
            check(!Policy.builtInMatches(label), "reject ambiguous skip: " + label);
        }
        check(!Policy.builtInMatches(null), "null label");
        for (String label : new String[]{"确认", "允许", "付款", "跳过并支付", "Install", "BUY", "Accept", "Download"}) {
            check(!Policy.isSafeLabel(label), "reject sensitive action " + label);
        }
    }

    public static void packageScope() {
        check(!Policy.allowedPackage(PKG, OWN, set(), set()), "new apps off");
        check(Policy.allowedPackage(PKG, OWN, set(PKG), set()), "explicit opt in");
        check(!Policy.allowedPackage(PKG, OWN, set(PKG), set(PKG)), "whitelist always wins");
        for (String pkg : new String[]{OWN, "com.android.systemui", "com.android.settings", "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.packageinstaller", "com.google.android.packageinstaller"}) {
            check(!Policy.allowedPackage(pkg, OWN, set(pkg), set()), "protected package: " + pkg);
        }
        check(!Policy.allowedPackage(null, OWN, set(), set()), "null package");
        check(!Policy.allowedPackage("*", OWN, set("*"), set()), "wildcard package");
    }

    public static void literalRules() {
        Rule text = new Rule("one", PKG, "关闭广告", "", true);
        Rule id = new Rule("two", PKG, "跳过", PKG + ":id/skip", true);
        Rule disabled = new Rule("three", PKG, "跳过", "", false);
        check(text.matches(PKG, "关闭广告", null), "literal label");
        check(!text.matches("com.other.app", "关闭广告", null), "package isolated");
        check(!text.matches(PKG, "关闭广告并领取", null), "no substring match");
        check(id.matches(PKG, "跳过", PKG + ":id/skip"), "id and text");
        check(!id.matches(PKG, "购买", PKG + ":id/skip"), "id cannot bypass label");
        check(!id.matches(PKG, "跳过", PKG + ":id/buy"), "text cannot bypass id");
        check(!disabled.matches(PKG, "跳过", null), "disabled rule");
        check(!text.matches(PKG, null, null), "null text fails closed");
        check(Policy.matchingRule(PKG, "跳过", null, false, Collections.emptyList()) == null, "builtin disabled");
        check("builtin.skip".equals(Policy.matchingRule(PKG, "跳过", null, true, Collections.emptyList())), "builtin on");
        check("one".equals(Policy.matchingRule(PKG, "关闭广告", null, false, Arrays.asList(text))), "custom match");
        rejects(() -> new Rule("one", "*", "跳过", "", true), "no all-app rules");
        rejects(() -> new Rule("one", PKG, "允许", "", true), "no sensitive custom rule");
        rejects(() -> new Rule("one", PKG, "跳过", "com.other.app:id/skip", true), "id must belong to package");
        rejects(() -> new Rule("one", PKG, "跳过", PKG + ":id/.*", true), "no id regex");
        rejects(() -> new Rule("", PKG, "跳过", "", true), "blank rule id");
        rejects(() -> new Rule("one", PKG, "", "", true), "blank text");
    }

    public static void geometry() {
        check(Policy.safeBounds(820, 80, 980, 160, 0, 0, 1080, 1920), "small upper right");
        check(!Policy.safeBounds(0, 0, 1080, 1920, 0, 0, 1080, 1920), "never full-screen ad container");
        check(!Policy.safeBounds(0, 80, 180, 160, 0, 0, 1080, 1920), "never upper-left back button");
        check(!Policy.safeBounds(820, 1500, 980, 1600, 0, 0, 1080, 1920), "never bottom purchase button");
        check(!Policy.safeBounds(820, -10, 980, 160, 0, 0, 1080, 1920), "outside window");
        check(!Policy.safeBounds(980, 80, 820, 160, 0, 0, 1080, 1920), "inverted bounds");
        check(!Policy.safeBounds(820, 80, 980, 80, 0, 0, 1080, 1920), "zero-sized bounds");
        check(!Policy.safeBounds(820, 80, 980, 160, 0, 0, 0, 0), "empty window");
        check(!Policy.safeBounds(820, 80, 980, 160, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE), "overflow-sized window");
        check(Policy.safeBounds(720, 280, 880, 360, 100, 200, 1000, 1800), "window offset supported");
        check(Policy.countdownSkip("跳过 4") && Policy.countdownSkip("Skip 12"), "numeric countdown skip labels qualify");
        check(!Policy.countdownSkip("跳过") && !Policy.countdownSkip("Skip ad") && !Policy.countdownSkip("取消"), "bare labels do not qualify for the corner band");
        check(Policy.countdownSkipBounds(800, 2200, 1050, 2320, 0, 0, 1080, 2408), "countdown skip allowed in the small bottom-right band");
        check(!Policy.countdownSkipBounds(100, 2200, 300, 2320, 0, 0, 1080, 2408), "countdown skip not bottom-left");
        check(!Policy.countdownSkipBounds(800, 1200, 1050, 1400, 0, 0, 1080, 2408), "countdown skip not middle");
        check(!Policy.countdownSkipBounds(0, 0, 1080, 2408, 0, 0, 1080, 2408), "countdown skip never full screen");
        check(!Policy.countdownSkipBounds(800, 2200, 1050, 2320, 0, 0, 1080, 2300), "countdown skip must be inside the window");
        check(!Policy.countdownSkipBounds(820, 80, 980, 160, 0, 0, 1080, 1920), "top-right corner alone is not enough for the new band");
    }

    public static void sessions() {
        SessionGate gate = new SessionGate();
        check(!gate.canAttempt(PKG, 0), "no session before window event");
        gate.foreground(PKG, 100);
        check(gate.canAttempt(PKG, 100), "foreground opens budget");
        check(!gate.canAttempt("com.other.app", 100), "wrong foreground");
        check(!gate.canAttempt(PKG, 99), "non-monotonic time rejected");
        gate.foreground(PKG, 9000);
        check(!gate.canAttempt(PKG, 10100), "same-app window changes do not extend 10s");
        gate.foreground("com.other.app", 11000);
        gate.foreground(PKG, 12000);
        gate.recordAttempt(12000);
        check(!gate.canAttempt(PKG, 13000), "failure/success both consume budget");
        gate.foreground("com.other.app", 12100);
        check(!gate.canAttempt("com.other.app", 12100), "cross-app rate limit");
        check(gate.canAttempt("com.other.app", 13500), "rate limit expires");
        gate.reset();
        check(!gate.canAttempt("com.other.app", 14000), "pause invalidates session");
        gate.foreground(PKG, 15000);
        check(gate.canAttempt(PKG, 24999), "last millisecond in window");
        check(!gate.canAttempt(PKG, 25000), "strict expiry");
    }

    public static void configuration() throws Exception {
        Config blank = new Config();
        check(!blank.master && !blank.logging && blank.enabledApps.isEmpty(), "safe initial state");
        blank.enabledApps.add(PKG); blank.whitelist.add(PKG);
        blank.localRevision = 12345;
        blank.master = true; blank.logging = true; blank.privileged = true; blank.biliPause = true;
        blank.rules.add(new Rule("first", PKG, "跳过", PKG + ":id/skip", true));
        String json = blank.toJson().toString();
        check(!json.contains("localRevision"), "private revision never exported");
        Config roundTrip = Config.fromJson(json);
        check(roundTrip.localRevision == 0, "rule files cannot recreate private revision");
        check(roundTrip.master && roundTrip.logging, "private config retains local state");
        check(roundTrip.whitelist.contains(PKG) && roundTrip.enabledApps.contains(PKG), "whitelist conflict preserved for deny-first decision");
        check(roundTrip.rules.get(0).viewId.equals(PKG + ":id/skip"), "rule round trip");
        Config imported = Config.fromImport(json);
        check(!imported.master && !imported.logging && !imported.privileged && !imported.biliPause, "import always paused, logs off, ordinary engine");
        check(roundTrip.privileged, "local privileged choice persists");
        check(!Config.fromJson("{\"version\":1,\"builtin\":true,\"enabledApps\":[],\"whitelist\":[],\"rules\":[]}").privileged, "v0.1 files remain ordinary");
        check(imported.rules.size() == 1, "import preserves rules");
        rejects(() -> Config.fromJson("not json"), "non JSON");
        rejects(() -> Config.fromJson(json.replace("\"version\":1", "\"version\":99")), "unsupported version");
        rejects(() -> Config.fromJson(json.replace("\"master\":true", "\"master\":\"true\"")), "boolean type strict");
        rejects(() -> Config.fromJson(json.replace("\"label\":\"跳过\"", "\"label\":12")), "label type strict");
        String duplicate = new Config().toJson().toString().replace("\"rules\":[]", "\"rules\":[" + blank.toJson().getJSONArray("rules").get(0) + "," + blank.toJson().getJSONArray("rules").get(0) + "]");
        rejects(() -> Config.fromJson(duplicate), "duplicate rule IDs");
        rejects(() -> Config.fromJson(json.replace(PKG, "*")), "invalid imported package");
        rejects(() -> Config.fromJson("{\"x\":" + String.join("", Collections.nCopies(25, "[")) + "0" + String.join("", Collections.nCopies(25, "]")) + "}"), "deeply nested input");
        rejects(() -> Config.fromJson(String.join("", Collections.nCopies(262145, " "))), "oversized input");
        rejects(() -> Config.fromJson("{\"version\":1"), "truncated input");
        rejects(() -> Config.fromJson(json.replace("\"whitelist\":[\"" + PKG + "\"]", "\"whitelist\":[\"" + PKG + "\",\"" + PKG + "\"]")), "duplicate packages");
        Config many = new Config();
        for (int i = 0; i <= Config.MAX_RULES; i++) many.rules.add(new Rule("rule" + i, PKG, "跳过", "", true));
        rejects(() -> Config.fromJson(many.toJson().toString()), "rule count cap");
        Config tooManyApps = new Config();
        for (int i = 0; i < 1001; i++) tooManyApps.enabledApps.add("com.example.app" + i);
        rejects(() -> Config.fromJson(tooManyApps.toJson().toString()), "package count cap");
    }

    public static void scanBudgets() {
        ScanBudget budget = new ScanBudget();
        check(budget.tryScan(0), "first event may scan");
        check(!budget.tryScan(349), "burst content events throttled");
        check(!budget.tryScan(-1), "backward clock rejected");
        for (int i = 1; i < ScanBudget.MAX_SCANS; i++) check(budget.tryScan(i * 350L), "bounded scan " + i);
        check(!budget.tryScan(10000), "hard per-session query budget");
        check(!budget.tryScan(50000), "idle time does not replenish budget");
        budget.reset();
        check(budget.tryScan(50000), "new foreground replenishes budget");
    }

    public static void pauseScenes() throws Exception {
        String pkg = PausePolicy.PACKAGE, activity = PausePolicy.ACTIVITY;
        check(PausePolicy.countdown(pkg, activity, "取消", Arrays.asList("2秒", "后将展示广告", "取消")), "pause countdown semantic guard");
        check(PausePolicy.countdown(pkg, activity, "取消", Arrays.asList("1秒后将展示广告", "取消")), "live countdown notice in one text node");
        check(PausePolicy.countdown(pkg, activity, "取消", Arrays.asList("10秒后将展示广告", "取消")), "multi-digit live countdown notice");
        check(!PausePolicy.countdown(pkg, activity, "取消", Arrays.asList("稍后将展示广告", "取消")), "loose wording rejected");
        check(!PausePolicy.countdown(pkg, activity, "取消", Arrays.asList("取消")), "ordinary cancel never matches");
        check(!PausePolicy.countdown(pkg, activity, "确定", Arrays.asList("后将展示广告", "取消")), "only the literal cancel label is accepted");
        check(!PausePolicy.countdown(pkg, "android.app.Dialog", "取消", Arrays.asList("后将展示广告", "取消")), "wrong activity rejected");
        check(!PausePolicy.countdown("com.other.app", activity, "取消", Arrays.asList("后将展示广告", "取消")), "pause package isolated");
        check(PausePolicy.countdown(pkg, activity, "取消", Arrays.asList("已为您定位至 00:30", "后将展示广告", "取消")), "extra location prompt does not shift ordinal selector");
        check(PauseSourceHint.classify(pkg, activity, Arrays.asList("3秒", "后将展示广告", "取消"), true) == PauseSourceHint.Verdict.HIT, "source hint recognises countdown group");
        check(PauseSourceHint.classify(pkg, activity, Arrays.asList("1秒后将展示广告", "取消"), true) == PauseSourceHint.Verdict.HIT, "source hint recognises joined countdown");
        check(PauseSourceHint.classify(pkg, activity, Arrays.asList("取消"), true) == PauseSourceHint.Verdict.MISS, "complete small group without notice is MISS");
        check(PauseSourceHint.classify(pkg, activity, Arrays.asList("取消"), false) == PauseSourceHint.Verdict.UNKNOWN, "incomplete snapshot is UNKNOWN");
        check(PauseSourceHint.classify(pkg, activity, Arrays.asList("请取消", "后将展示广告"), true) == PauseSourceHint.Verdict.MISS, "loose cancel text is not HIT");
        check(PauseSourceHint.classify(pkg, "android.app.Dialog", Arrays.asList("取消", "后将展示广告"), true) == PauseSourceHint.Verdict.UNKNOWN, "source hint isolated by activity");
        check(PauseSourceHint.classify("com.other.app", activity, Arrays.asList("取消", "后将展示广告"), true) == PauseSourceHint.Verdict.UNKNOWN, "source hint isolated by package");
        check(PauseSourceHint.classify(pkg, activity, Arrays.asList("取消", "稍后将展示广告"), true) == PauseSourceHint.Verdict.MISS, "source hint does not loosen notice grammar");
        check(PausePolicy.close(pkg, activity, "关闭暂停页", true), "explicit close with ad control");
        check(!PausePolicy.close(pkg, activity, "关闭", true), "ambiguous close rejected");
        check(!PausePolicy.close(pkg, activity, "关闭暂停页", false), "close requires nearby ad control");
        check(PausePolicy.safeBounds(500, 800, 580, 850, 0, 0, 1080, 1920), "small contextual control can be below startup zone");
        check(!PausePolicy.safeBounds(0, 0, 1080, 1920, 0, 0, 1080, 1920), "context never clicks entire ad");
        check(!PausePolicy.safeBounds(10, -5, 80, 20, 0, 0, 1080, 1920), "context inside window only");
        PauseGate gate = new PauseGate();
        check(gate.scan(0), "first contextual event");
        check(!gate.scan(749), "context event burst throttled");
        check(gate.scan(750), "context interval expires");
        check(gate.mayAttempt(PausePolicy.COUNTDOWN, 0), "first pause action");
        gate.attempt(PausePolicy.COUNTDOWN, 0);
        check(gate.needsAbsenceObservation(), "a latched attempt must keep the original full matcher observing absence");
        check(!gate.mayAttempt(PausePolicy.COUNTDOWN, 3000), "persistent control never re-clicked");
        check(gate.mayAttempt(PausePolicy.CLOSE, 3000), "different pause stage can be closed after cooldown");
        gate.observed(false, 1000); gate.observed(false, 2500);
        check(!gate.needsAbsenceObservation(), "stable absence rearmed so the source-hint prefilter can run again");
        check(!gate.mayAttempt(PausePolicy.CLOSE, 2999), "global scene cooldown");
        check(gate.mayAttempt(PausePolicy.CLOSE, 3000), "stable absence rearms");
        for (int i = 1; i < 10; i++) { gate.leave(); gate.attempt(PausePolicy.CLOSE, i * 3000); }
        gate.leave(); check(!gate.mayAttempt(PausePolicy.CLOSE, 50000), "context safety attempt cap");
        check(gate.mayAttempt(PausePolicy.CLOSE, 600000), "context cap resets after ten minutes");
        check(!Config.fromImport("{\"version\":1,\"builtin\":true,\"biliPause\":true,\"enabledApps\":[],\"whitelist\":[],\"rules\":[]}").biliPause, "files cannot opt into persistent content monitoring");
    }

    public static void externalImports() throws Exception {
        String simple="{\"apps\":[{\"id\":\"com.example.video\",\"groups\":[{\"key\":1,\"name\":\"ad\",\"rules\":[\"[text='跳过广告']\"]}]}]}";
        RuleImport.Report good=RuleImport.parse(simple, java.util.Collections.emptyList());
        RuleImport.Report filtered=RuleImport.parseForApps(simple,Collections.emptyList(),Collections.singleton("com.other.app"));
        check(filtered.rules.isEmpty() && filtered.considered==1 && filtered.skipped==1,"installed-package filter retains source inventory and explicit rejection");
        check(good.rules.size()==1 && !good.rules.get(0).enabled && good.rules.get(0).textOnly,"GKD exact text imported disabled without losing field");
        check(Policy.matchingNodeRule("com.example.video",null,"跳过广告","",false,java.util.Arrays.asList(new Rule("g","com.example.video","跳过广告","",true,true)))==null,"GKD text is not widened to content-description");
        NodeSelector.Node node = new NodeSelector.Node(); node.text="跳过广告"; node.name="android.widget.TextView"; node.visible=true;node.clickable=true;
        Rule constrained=RuleImport.parse(simple.replace("\"key\":1", "\"activityIds\":[\"A\"],\"key\":1"),java.util.Collections.emptyList()).rules.get(0);
        check(constrained.gkd.matches(node,"com.example.video","A",1,100),"preserve imported activity condition");
        check(!constrained.gkd.matches(node,"com.example.video","B",1,100),"activity mismatch never widened");
        Rule contains=RuleImport.parse(simple.replace("[text='跳过广告']","[text*='跳过']"),java.util.Collections.emptyList()).rules.get(0);
        check(contains.gkd.matches(node,"com.example.video",null,-1,100),"supported substring operator preserved in compiled selector");
        check(RuleImport.parse(simple.replace("[text='跳过广告']","[text='领取奖励']"),java.util.Collections.emptyList()).rules.isEmpty(),"never import reward click");
        Rule versioned=RuleImport.parse(simple.replace("\"groups\":", "\"versionCodes\":[123],\"groups\":"),java.util.Collections.emptyList()).rules.get(0);
        check(versioned.gkd.matches(node,"com.example.video",null,123,100),"known package version matches");
        check(!versioned.gkd.matches(node,"com.example.video",null,124,100)&&!versioned.gkd.matches(node,"com.example.video",null,-1,100),"mismatched or unknown version fails closed");
        String pkg="com.example.video";
        org.json.JSONObject words=new org.json.JSONObject().put("keywords_append",new org.json.JSONArray().put("=跳过广告").put("跳过").put("=领取奖励"));
        String ltt=new org.json.JSONArray().put(new org.json.JSONObject().put(Integer.toString(pkg.hashCode()),words.toString())).toString();
        RuleImport.Report l=RuleImport.parse(ltt,java.util.Arrays.asList(pkg));
        check(l.rules.size()==1 && l.skipped==2,"LTT hash resolved only against local package list with exact safe labels");
        check(RuleImport.parse(ltt,java.util.Collections.emptyList()).rules.isEmpty(),"unresolved hash rejected");
        String collision=new org.json.JSONArray().put(new org.json.JSONObject().put(Integer.toString("com.Aa".hashCode()),words)).toString();
        check("com.Aa".hashCode()=="com.BB".hashCode(),"collision fixture");
        check(RuleImport.parse(collision,java.util.Arrays.asList("com.Aa","com.BB")).rules.isEmpty(),"hash collision never guesses package");
        Config original=new Config(); original.manualExit=true;original.videoApps.add(pkg);original.biliPause=true;
        Config imported=Config.fromImport(original.toJson().toString());
        check(!imported.manualExit && imported.videoApps.isEmpty() && !imported.biliPause,"import never authorizes ongoing scenes or manual exits");
        check(VideoPolicy.label("跳过广告") && VideoPolicy.label("Skip ad"),"explicit video skip labels");
        check(!VideoPolicy.label("关闭") && !VideoPolicy.label("跳过") && !VideoPolicy.label("点击领取奖励") && !VideoPolicy.label("立即下载"),"video rules reject generic close/reward/download");
    }

    public static void json5SelectorsAndOutcomes() throws Exception {
        org.json.JSONObject parsed=(org.json.JSONObject)Json5.parse("\ufeff/* comment */ { id:667, text:'https://example.test/a//b', nested:[true,null,0x10,], escaped:'\\x41', }");
        check(parsed.getInt("id")==667 && parsed.getString("text").contains("//b") && parsed.getString("escaped").equals("A"),"JSON5 comments, quotes, URLs and escapes");
        rejects(()->Json5.parse("{a:1,a:2}"),"duplicate JSON5 keys rejected");
        rejects(()->Json5.parse("{a:NaN}"),"nonfinite JSON5 rejected");
        rejects(()->Json5.parse("{a:1} garbage"),"trailing payload rejected");
        rejects(()->Json5.parse("{a:1/*}"),"unclosed comments rejected");
        rejects(()->Json5.parse("[1,,2]"),"sparse arrays rejected");
        rejects(()->Json5.parse(String.join("",Collections.nCopies(50,"["))+"0"+String.join("",Collections.nCopies(50,"]"))),"JSON5 depth limit");
        NodeSelector.Node n=new NodeSelector.Node();n.text="跳过广告";n.id="com.test.app:id/skip";n.name="android.widget.TextView";n.clickable=true;n.visible=true;n.width=100;n.height=40;
        check(new NodeSelector("TextView[(text='跳过广告'||desc='Skip ad')&&clickable=true][width<200][vid='skip']").matches(n),"boolean precedence, class, field, geometry predicates");
        check(!new NodeSelector("[text='other'||desc='other'][clickable=true]").matches(n),"OR does not discard predicates");
        check(!new NodeSelector("[width<40||height>90]").matches(n),"numeric OR semantics");
        rejects(()->new NodeSelector("[text='跳过'] < FrameLayout"),"no relationship downgrade");
        rejects(()->new NodeSelector("[text~='.*']"),"unbounded regex rejected");
        rejects(()->new NodeSelector("[parent.childCount=1]"),"no unsupported function/property downgrade");
        check(VideoPolicy.explicitPlayerSkip(VideoPolicy.YOUTUBE, VideoPolicy.YOUTUBE+":id/skip_ad_button", "Skip ad"),"explicit player ID plus skip label");
        check(!VideoPolicy.explicitPlayerSkip("other.app", VideoPolicy.YOUTUBE+":id/skip_ad_button", "Skip ad") && !VideoPolicy.explicitPlayerSkip(VideoPolicy.YOUTUBE, VideoPolicy.YOUTUBE+":id/skip_ad_button", "领取奖励"),"player never widens package or reward text");
        OutcomeGate result=new OutcomeGate();
        check(!result.observe(true,false),"one absence insufficient");
        check(!result.observe(false,false),"invalid window clears evidence");
        check(!result.observe(true,false)&&!result.observe(true,true),"present target resets evidence");
        check(!result.observe(true,false)&&result.observe(true,false),"two consecutive valid absences confirm");
        Config c=new Config();
        c.rules.add(new Rule("structured","com.test.app","GKD 条件","",false,true,new GkdSpec(new org.json.JSONObject().put("selector","[text='跳过广告']").put("windowMs",500).put("contexts",new org.json.JSONArray()))));
        check(c.toJson().getInt("version")==2,"structured backups explicitly require schema 2 so older engines reject instead of erasing predicates");
        rejects(()->Config.fromJson(c.toJson().put("version",1).toString()),"structured schema downgrade rejected");
        Config round=Config.fromJson(c.toJson().toString());check(round.rules.get(0).gkd!=null && round.rules.get(0).gkd.windowMs==500,"structured predicates survive native backup");
        check(!round.rules.get(0).gkd.matches(n,"com.test.app",null,-1,501),"imported short match time enforced");
    }

    public static void keepAliveNotice() {
        check(KeepAliveNotice.battery(null) == KeepAliveNotice.Battery.UNKNOWN, "unknown battery state must not be reported as optimized");
        check(KeepAliveNotice.battery(false) == KeepAliveNotice.Battery.UNOPTIMIZED, "not ignoring battery optimizations = unoptimized");
        check(KeepAliveNotice.battery(true) == KeepAliveNotice.Battery.OPTIMIZED, "ignoring battery optimizations = optimized");
        check(KeepAliveNotice.showRequestAction(KeepAliveNotice.Battery.UNOPTIMIZED), "unoptimized state offers the request action");
        check(!KeepAliveNotice.showRequestAction(KeepAliveNotice.Battery.OPTIMIZED), "optimized state hides the request action");
        check(!KeepAliveNotice.showRequestAction(KeepAliveNotice.Battery.UNKNOWN), "unknown state hides the request action");
        check(KeepAliveNotice.showCard(true) && !KeepAliveNotice.showCard(false), "battery card only with accessibility enabled");
    }

    public static void main(String[] args) throws Exception {
        labels(); packageScope(); literalRules(); geometry(); sessions(); configuration(); scanBudgets(); pauseScenes(); externalImports(); json5SelectorsAndOutcomes(); keepAliveNotice();
        String fixture = System.getenv("GKD_FIXTURE_JSON5");
        if(fixture!=null) {
            String source=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(fixture)), java.nio.charset.StandardCharsets.UTF_8);
            RuleImport.Report report=RuleImport.parse(source,Collections.emptyList());
            System.out.println("GKD_INVENTORY: "+report.summary().toString());
            check(report.apps==1019 && report.considered==4038 && report.sourceVersion==652,"pinned 667 v652 full-size metadata");
            check(report.rules.size()>0 && report.skipped>0,"real subscription has both supported conditions and explicit rejections");
            java.nio.file.Files.write(java.nio.file.Paths.get("gkd-compatibility-report.json"),report.summary().toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            System.out.println("GKD_COMPATIBILITY: "+report.summary().toString());
        }
        System.out.println("PASS: " + assertions + " safety assertions");
    }
}
