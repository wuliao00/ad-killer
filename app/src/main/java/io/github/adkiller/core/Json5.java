package io.github.adkiller.core;

import org.json.*;
import java.math.BigDecimal;

/** Independent bounded data parser. No eval, scripts, includes or network. */
public final class Json5 {
    public static final int MAX_BYTES = 4 * 1024 * 1024;
    private final String input;
    private int at, values;
    private final int maxDepth,maxValues;
    private Json5(String input,int maxDepth,int maxValues) { this.input=input;this.maxDepth=maxDepth;this.maxValues=maxValues; }
    public static Object parse(String input) throws JSONException {
        if(input==null || input.length()>MAX_BYTES) throw new IllegalArgumentException("文件超过 4 MiB 限制");
        return parseBounded(input,MAX_BYTES,48,200000);
    }
    /** Package-only tighter data budgets; the public subscription parser keeps its original limits. */
    static Object parseBounded(String input,int maxChars,int maxDepth,int maxValues) throws JSONException {
        if(maxChars<1 || maxChars>MAX_BYTES || maxDepth<1 || maxDepth>48 || maxValues<1 || maxValues>200000)
            throw new IllegalArgumentException("Invalid data parser budget");
        if(input==null || input.length()>maxChars) throw new IllegalArgumentException("文件超过本次容量限制");
        if(input.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>MAX_BYTES)throw new IllegalArgumentException("文件超过 4 MiB 限制");
        Json5 p=new Json5(input,maxDepth,maxValues); Object value=p.value(0); p.space();
        if(p.at!=input.length()) throw p.bad();
        return value;
    }
    private JSONException bad() { return new JSONException("JSON5 结构或数据不支持，位置 "+at); }
    private void space() throws JSONException {
        while(at<input.length()) {
            char c=input.charAt(at);
            if(Character.isWhitespace(c)||c=='\ufeff'){at++;continue;}
            if(c=='/'&&at+1<input.length()) {
                char n=input.charAt(at+1);
                if(n=='/') {at+=2;while(at<input.length()&&input.charAt(at)!='\n'&&input.charAt(at)!='\r')at++;continue;}
                if(n=='*') {int end=input.indexOf("*/",at+2);if(end<0)throw bad();at=end+2;continue;}
            }
            return;
        }
    }
    private boolean eat(char c) throws JSONException {space();if(at<input.length()&&input.charAt(at)==c){at++;return true;}return false;}
    private Object value(int depth) throws JSONException {
        if(depth>maxDepth||++values>maxValues) throw bad();
        space();if(at==input.length())throw bad();char c=input.charAt(at);
        if(c=='{'||c=='[') {
            at++;
            if(c=='{') {
                JSONObject obj=new JSONObject();if(eat('}'))return obj;
                do {
                    space();if(at==input.length())throw bad();char quote=input.charAt(at);
                    String key=quote=='"'||quote=='\''?string():identifier();
                    if(obj.has(key)||!eat(':'))throw bad();obj.put(key,value(depth+1));
                    if(eat('}'))return obj;if(!eat(','))throw bad();if(eat('}'))return obj;
                }while(true);
            } else {
                JSONArray arr=new JSONArray();if(eat(']'))return arr;
                do {arr.put(value(depth+1));if(eat(']'))return arr;if(!eat(','))throw bad();if(eat(']'))return arr;}while(true);
            }
        }
        if(c=='"'||c=='\'')return string();
        int start=at;
        while(at<input.length() && !Character.isWhitespace(input.charAt(at)) && ",]}:/".indexOf(input.charAt(at))<0)at++;
        String token=input.substring(start,at);
        if(token.equals("null"))return JSONObject.NULL;if(token.equals("true"))return true;if(token.equals("false"))return false;
        if(token.length()>100)throw bad();
        try {
            if(token.matches("[+-]?0[xX][0-9a-fA-F]+")) {
                boolean negative=token.charAt(0)=='-';String hex=token.replaceFirst("^[+-]?0[xX]","");
                long n=Long.parseLong(hex,16);return negative?-n:n;
            }
            if(!token.matches("[+-]?(?:0|[1-9][0-9]*)(?:\\.[0-9]*)?(?:[eE][+-]?[0-9]+)?|[+-]?\\.[0-9]+(?:[eE][+-]?[0-9]+)?"))throw bad();
            BigDecimal n=new BigDecimal(token);
            if(n.scale()<=0 && n.precision()<19)return n.longValueExact();
            double v=n.doubleValue();if(!Double.isFinite(v))throw bad();return v;
        } catch(NumberFormatException|ArithmeticException ex) {throw bad();}
    }
    private String identifier() throws JSONException {
        int start=at;
        if(at==input.length()||!(Character.isLetter(input.charAt(at))||input.charAt(at)=='_'||input.charAt(at)=='$'))throw bad();at++;
        while(at<input.length()&&(Character.isLetterOrDigit(input.charAt(at))||input.charAt(at)=='_'||input.charAt(at)=='$'))at++;
        return input.substring(start,at);
    }
    private String string() throws JSONException {
        char quote=input.charAt(at++);StringBuilder result=new StringBuilder();
        while(at<input.length()) {
            char c=input.charAt(at++);
            if(c==quote)return result.toString();if(c=='\n'||c=='\r'||c<32)throw bad();
            if(c=='\\') {
                if(at==input.length())throw bad();char esc=input.charAt(at++);
                switch(esc) {
                    case '\n':continue;case '\r':if(at<input.length()&&input.charAt(at)=='\n')at++;continue;
                    case 'n':c='\n';break;case 'r':c='\r';break;case 't':c='\t';break;case 'b':c='\b';break;case 'f':c='\f';break;
                    case 'v':c=11;break;case '0':if(at<input.length()&&Character.isDigit(input.charAt(at)))throw bad();c=0;break;
                    case 'x':case 'u':
                        int count=esc=='x'?2:4;if(at+count>input.length())throw bad();
                        if(!input.substring(at,at+count).matches("[0-9a-fA-F]+"))throw bad();
                        try{c=(char)Integer.parseInt(input.substring(at,at+count),16);}catch(NumberFormatException ex){throw bad();}at+=count;break;
                    default:if(Character.isDigit(esc))throw bad();c=esc;
                }
            }
            result.append(c);if(result.length()>32768)throw bad();
        }
        throw bad();
    }
}
