package io.github.adkiller.core;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Recognition-only single-line tensor/CTC codec. No Android, model, I/O, action or text storage. */
public final class OcrLine {
    public static final int HEIGHT=48,WIDTH=320,STEPS=40,CLASSES=18710;
    private OcrLine(){}
    public interface Rows {
        int width(); int height();
        /** Read only the selected source columns; destination.length is exactly width. */
        void read(int[] destination,int left,int y,int width);
    }
    private static void current(BooleanSupplier allowed){
        if(Thread.currentThread().isInterrupted() || !allowed.getAsBoolean())throw new CancellationException();
    }
    public static final class Input {
        public final float[] bgr;
        public final int resizedWidth;
        private Input(float[] bgr,int width){this.bgr=bgr;resizedWidth=width;}
    }
    /** Pixel-centre bilinear resize preserving aspect ratio, H48, then zero padding to W320.
     * Long lines are rejected, NOT squashed/clipped. Only two selected source rows are buffered.
     */
    public static Input prepare(Rows source,RoiTemplate.Roi roi,BooleanSupplier allowed){
        if(source==null || roi==null || allowed==null || source.width()<1 || source.height()<1
                || source.width()>8192 || source.height()>8192 || (long)source.width()*source.height()>8000000
                || roi.left<0 || roi.top<0 || roi.right<=roi.left || roi.bottom<=roi.top
                || roi.right>source.width() || roi.bottom>source.height())throw new IllegalArgumentException("Invalid OCR line");
        current(allowed);
        int width=roi.right-roi.left,height=roi.bottom-roi.top;
        int resized=(int)(((long)HEIGHT*width+height-1)/height);
        if(resized<1 || resized>WIDTH)throw new IllegalArgumentException("OCR line aspect ratio exceeds fixed input");
        float[] tensor=new float[3*HEIGHT*WIDTH];
        int[] first=new int[width],second=new int[width];int oldFirst=-1,oldSecond=-1;
        for(int y=0;y<HEIGHT;y++){
            current(allowed);
            double sy=Math.max(0,Math.min(height-1,(y+.5)*height/HEIGHT-.5));
            int y0=(int)sy,y1=Math.min(height-1,y0+1);double dy=sy-y0;
            if(y0!=oldFirst){
                if(y0==oldSecond){int[] swap=first;first=second;second=swap;oldSecond=oldFirst;oldFirst=y0;}
                else {source.read(first,roi.left,roi.top+y0,width);oldFirst=y0;current(allowed);}
            }
            if(y1!=oldSecond){source.read(second,roi.left,roi.top+y1,width);oldSecond=y1;current(allowed);}
            for(int x=0;x<resized;x++){
                double sx=Math.max(0,Math.min(width-1,(x+.5)*width/resized-.5));
                int x0=(int)sx,x1=Math.min(width-1,x0+1);double dx=sx-x0;
                int a=first[x0],b=first[x1],c=second[x0],d=second[x1];
                if((a>>>24)!=255 || (b>>>24)!=255 || (c>>>24)!=255 || (d>>>24)!=255)
                    throw new IllegalArgumentException("Transparent OCR input");
                for(int channel=0;channel<3;channel++){
                    int shift=channel*8; // Android ARGB -> B, G, R planes, never RGB by accident.
                    double top=((a>>>shift)&255)*(1-dx)+((b>>>shift)&255)*dx;
                    double bottom=((c>>>shift)&255)*(1-dx)+((d>>>shift)&255)*dx;
                    tensor[channel*HEIGHT*WIDTH+y*WIDTH+x]=(float)((top*(1-dy)+bottom*dy)/127.5-1);
                }
            }
        }
        current(allowed);return new Input(tensor,resized);
    }
    public static String[] dictionary(String metadata){
        if(metadata==null || metadata.length()>262144)throw new IllegalArgumentException("Invalid OCR dictionary");
        String[] characters=metadata.split("\n",-1);
        // The reviewed model has no trailing newline; don't silently change dictionary indices.
        if(characters.length!=CLASSES-2)throw new IllegalArgumentException("Unexpected OCR dictionary size");
        String[] result=new String[CLASSES];result[0]="";result[CLASSES-1]=" ";
        for(int i=0;i<characters.length;i++){
            if(characters[i].isEmpty() || characters[i].length()>16)throw new IllegalArgumentException("Invalid OCR symbol");
            result[i+1]=characters[i];
        }
        return result;
    }
    public static final class Text {
        public final String value;
        public final float confidence;
        private Text(String value,float confidence){this.value=value;this.confidence=confidence;}
    }
    /** Greedy CTC: remove blank=0 and only consecutive repeats, including repeat reset by blank.
     * Confidence is mean selected-symbol probability, NOT an ad/safety/action probability.
     */
    public static Text decode(float[][] output,String[] dictionary,BooleanSupplier allowed){
        if(output==null || output.length!=STEPS || dictionary==null || dictionary.length!=CLASSES || allowed==null)
            throw new IllegalArgumentException("Unexpected OCR output");
        StringBuilder text=new StringBuilder();int previous=-1,count=0;double confidence=0;
        for(float[] row:output){
            current(allowed);
            if(row==null || row.length!=CLASSES)throw new IllegalArgumentException("Unexpected OCR classes");
            int best=0;double sum=0;
            for(int i=0;i<row.length;i++){
                float value=row[i];
                if(!Float.isFinite(value) || value<0 || value>1)throw new IllegalArgumentException("Invalid OCR probabilities");
                sum+=value;if(value>row[best])best=i;
            }
            if(Math.abs(sum-1)>0.02)throw new IllegalArgumentException("OCR output is not probabilities");
            if(best!=0 && best!=previous){
                String symbol=dictionary[best];
                if(symbol==null || symbol.isEmpty() || symbol.length()>16)throw new IllegalArgumentException("Invalid OCR symbol");
                text.append(symbol);confidence+=row[best];count++;
            }
            previous=best;
        }
        current(allowed);return new Text(text.toString(),count==0?0:(float)(confidence/count));
    }
}
