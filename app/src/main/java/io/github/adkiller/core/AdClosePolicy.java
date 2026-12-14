package io.github.adkiller.core;

/** Explicit ad dismissal only. X/close/resource-ID guesses and coordinate fallback are not evidence. */
public final class AdClosePolicy {
    private AdClosePolicy() {}
    /** Bounded explicit close labels. Image buttons carry no text, so a precise description is the only evidence.
     *  Bare close verbs ("关闭"/"Close"/"Dismiss") stay rejected: they are not an explicit ad-close label and a
     *  misleading generic close can smuggle a sensitive action. "×"/"X"/resource IDs are never accepted either. */
    private static boolean explicit(String value) {
        if(value==null || value.length()>32)return false;
        String label=value.trim();
        return "关闭广告".equals(label) || "关闭此广告".equals(label) || "关闭弹窗广告".equals(label)
                || "关闭此".equals(label) || "关闭弹窗".equals(label)
                || "Close ad".equalsIgnoreCase(label) || "Dismiss ad".equalsIgnoreCase(label)
                || "稍后".equals(label) || "稍后再看".equals(label) || "Later".equalsIgnoreCase(label);
    }
    /** Empty image-button text is fine only with an explicit description. Conflicting channels refuse. */
    public static boolean label(String text,String description) {
        boolean hasText=text!=null && !text.trim().isEmpty();
        boolean hasDescription=description!=null && !description.trim().isEmpty();
        return (hasText || hasDescription) && (!hasText || explicit(text)) && (!hasDescription || explicit(description));
    }
    /** Small upper-right or lower-centre close control. Window-relative only, never a tap location. */
    public static boolean bounds(int left,int top,int right,int bottom,int wl,int wt,int wr,int wb) {
        long w=(long)wr-wl,h=(long)wb-wt,bw=(long)right-left,bh=(long)bottom-top;
        if(w<=0 || h<=0 || w>32768 || h>32768 || bw<=0 || bh<=0
                || left<wl || top<wt || right>wr || bottom>wb
                || bw>w*.22 || bh>h*.10 || bw*bh>w*h*.018)return false;
        return left>=wl+w*.55 && bottom<=wt+h*.40
                || left>=wl+w*.30 && right<=wl+w*.70 && top>=wt+h*.55 && bottom<=wt+h*.92;
    }
}
