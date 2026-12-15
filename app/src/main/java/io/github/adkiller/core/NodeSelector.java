package io.github.adkiller.core;

import java.util.*;
import java.util.regex.*;

/** Single-node GKD predicate subset. Unsupported syntax is an error, never erased. */
public final class NodeSelector {
    public static final class Node {
        public String text, desc, id, name;
        public int width, height, childCount;
        public boolean clickable, visible;
        Object get(String field) {
            switch(field) {
                case "text":return text;case "desc":return desc;case "id":return id;case "vid":return id==null||!id.contains(":id/")?null:id.substring(id.indexOf(":id/")+4);
                case "name":return name;case "width":return width;case "height":return height;case "childCount":return childCount;
                case "clickable":return clickable;case "visibleToUser":return visible;
                case "text.length":return text==null?null:text.length();case "desc.length":return desc==null?null:desc.length();
                default:throw new IllegalArgumentException("不支持的字段");
            }
        }
    }
    private interface Test { boolean test(Node n); }
    private static final Pattern ATOM=Pattern.compile("\\s*(text\\.length|desc\\.length|childCount|visibleToUser|clickable|width|height|text|desc|name|vid|id)\\s*(\\^=|\\$=|\\*=|!=|<=|>=|=|<|>)\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'|null|true|false|[0-9]+)\\s*");
    private final String expression;
    private final Test predicate;
    public NodeSelector(String expression) {
        if(expression==null||expression.length()>1024||!Policy.isSafeLabel(expression))throw invalid();
        this.expression=expression;int at=0;
        if(expression.startsWith("@"))at++;
        int begin=at;
        while(at<expression.length() && (Character.isJavaIdentifierPart(expression.charAt(at))||expression.charAt(at)=='.'||expression.charAt(at)=='*'))at++;
        String type=expression.substring(begin,at);
        if(!type.isEmpty()&&!type.equals("*")&&!type.matches("[A-Za-z][A-Za-z0-9_.$]*"))throw invalid();
        List<Test> tests=new ArrayList<>();
        while(at<expression.length()) {
            if(expression.charAt(at++)!='[')throw invalid();
            Expression parser=new Expression(expression,at);Test test=parser.or(0);parser.whitespace();
            at=parser.at;if(at==expression.length()||expression.charAt(at++)!=']')throw invalid();tests.add(test);
        }
        if(tests.isEmpty())throw invalid();
        predicate=n->{
            if(!type.isEmpty()&&!type.equals("*")&&(n.name==null||!(type.contains(".")?type.equals(n.name):n.name.endsWith("."+type)||n.name.equals(type))))return false;
            for(Test t:tests)if(!t.test(n))return false;return true;
        };
    }
    public boolean matches(Node node){return predicate.test(node);}
    public String expression(){return expression;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("选择器含未支持的关系、函数、正则或条件");}
    private static final class Expression {
        final String s;int at,atoms;
        Expression(String s,int at){this.s=s;this.at=at;}
        void whitespace(){while(at<s.length()&&Character.isWhitespace(s.charAt(at)))at++;}
        boolean eat(String token){whitespace();if(s.startsWith(token,at)){at+=token.length();return true;}return false;}
        Test or(int depth){Test a=and(depth);while(eat("||")){Test left=a,right=and(depth);a=n->left.test(n)||right.test(n);}return a;}
        Test and(int depth){Test a=atom(depth);while(eat("&&")){Test left=a,right=atom(depth);a=n->left.test(n)&&right.test(n);}return a;}
        Test atom(int depth){
            if(depth>8||++atoms>40)throw invalid();
            if(eat("(")){Test value=or(depth+1);if(!eat(")"))throw invalid();return value;}
            Matcher m=ATOM.matcher(s).region(at,s.length());if(!m.lookingAt())throw invalid();at=m.end();
            String field=m.group(1),op=m.group(2),literal=m.group(3);Object expected;
            boolean number=field.equals("width")||field.equals("height")||field.equals("childCount")||field.endsWith(".length");
            boolean bool=field.equals("clickable")||field.equals("visibleToUser");
            if(literal.startsWith("\"")||literal.startsWith("'")) {
                if(number||bool||!Arrays.asList("=","!=","^=","$=","*=").contains(op))throw invalid();
                try{expected=Json5.parse(literal);}catch(org.json.JSONException ex){throw invalid();}
            }else if(number){
                if(!literal.matches("[0-9]{1,8}")||!Arrays.asList("=","!=","<",">","<=",">=").contains(op))throw invalid();expected=Integer.valueOf(literal);
            }else if(bool){if(!(literal.equals("true")||literal.equals("false"))||!(op.equals("=")||op.equals("!=")))throw invalid();expected=Boolean.valueOf(literal);}
            else {if(!literal.equals("null")||!(op.equals("=")||op.equals("!=")))throw invalid();expected=null;}
            final Object value=expected;
            return n->{Object actual=n.get(field);
                if(op.equals("="))return Objects.equals(actual,value);if(op.equals("!="))return !Objects.equals(actual,value);
                if(actual==null||value==null)return false;
                if(actual instanceof Number && value instanceof Number){int x=((Number)actual).intValue(),y=((Number)value).intValue();switch(op){case "<":return x<y;case ">":return x>y;case "<=":return x<=y;case ">=":return x>=y;default:return false;}}
                if(!(actual instanceof String)||!(value instanceof String))return false;
                String x=(String)actual,y=(String)value;switch(op){case "^=":return x.startsWith(y);case "$=":return x.endsWith(y);case "*=":return x.contains(y);default:return false;}
            };
        }
    }
}
