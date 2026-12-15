package io.github.adkiller.core;

/** UI-only choices. Never used to translate matching literals, rule data, or engine protocols. */
public enum UiLanguage {
    SYSTEM(""), CHINESE("zh-Hans"), ENGLISH("en"), JAPANESE("ja");
    public final String tag;
    UiLanguage(String tag){this.tag=tag;}
    public static UiLanguage fromStored(String tag){
        for(UiLanguage value:values())if(value.tag.equals(tag))return value;
        return SYSTEM; // Invalid private preference must not force an arbitrary locale.
    }
    public static UiLanguage selection(String tag){
        for(UiLanguage value:values())if(value.tag.equals(tag))return value;
        throw new IllegalArgumentException("Unsupported UI language");
    }
}
