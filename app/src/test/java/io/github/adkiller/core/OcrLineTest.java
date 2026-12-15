package io.github.adkiller.core;

import java.util.*;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OcrLineTest {
    private static class Image implements OcrLine.Rows {
        final int width,height;int reads,maxRow;boolean current=true;
        Image(int width,int height){this.width=width;this.height=height;}
        public int width(){return width;}public int height(){return height;}
        public void read(int[] row,int left,int y,int count){
            assertTrue(left>=0 && y>=0 && left+count<=width && y<height);
            assertEquals(count,row.length);reads++;maxRow=Math.max(maxRow,count);
            for(int x=0;x<count;x++)row[x]=pixel(left+x,y);
        }
        int pixel(int x,int y){return 0xff000000|((x*61+y*17)&255)<<16|((x*13+y*31)&255)<<8|((x*7+y*3)&255);}
    }
    private static void refused(Runnable work){try{work.run();fail("Expected refusal");}catch(IllegalArgumentException|CancellationException expected){}}
    @Test public void solidArgbBecomesBgrWithNeutralZeroPadding(){
        Image image=new Image(1,1){@Override int pixel(int x,int y){return 0xff804020;}};
        OcrLine.Input input=OcrLine.prepare(image,new RoiTemplate.Roi(0,0,1,1),()->true);
        assertEquals(48,input.resizedWidth);assertEquals(3*48*320,input.bgr.length);
        for(int c=0;c<3;c++)for(int y=0;y<48;y++)for(int x=0;x<320;x++)
            assertEquals(x<48?((new int[]{32,64,128}[c])/127.5f-1):0,input.bgr[c*48*320+y*320+x],.000001f);
    }
    @Test public void offsetBilinearResizeAgreesWithIndependentPixelCentreOracle(){
        Image image=new Image(21,17);int l=3,t=4,w=11,h=7;
        OcrLine.Input input=OcrLine.prepare(image,new RoiTemplate.Roi(l,t,l+w,t+h),()->true);int rw=(int)Math.ceil(48.0*w/h);
        assertEquals(rw,input.resizedWidth);
        for(int y=0;y<48;y++)for(int x=0;x<rw;x++)for(int c=0;c<3;c++){
            double sx=Math.min(w-1,Math.max(0,(x+.5)*w/rw-.5)),sy=Math.min(h-1,Math.max(0,(y+.5)*h/48-.5));
            int x0=(int)Math.floor(sx),y0=(int)Math.floor(sy);double expected=0;
            for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++){
                int pixel=image.pixel(l+Math.min(w-1,x0+dx),t+Math.min(h-1,y0+dy));
                expected+=((pixel>>>(8*c))&255)*(dx==0?1-(sx-x0):sx-x0)*(dy==0?1-(sy-y0):sy-y0);
            }
            assertEquals((float)(expected/127.5-1),input.bgr[c*48*320+y*320+x],.000001f);
        }
    }
    @Test public void tallSourceReadsAtMostTwoSelectedRowsPerOutputRow(){
        Image image=new Image(4100,1100);OcrLine.Input input=OcrLine.prepare(image,new RoiTemplate.Roi(2,7,4098,1031),()->true);
        assertEquals(192,input.resizedWidth);assertTrue(image.reads<=96);assertEquals(4096,image.maxRow);
    }
    @Test public void longLinesInvalidBoundsAndDimensionsNeverStartSourceReads(){
        Image image=new Image(321,48);
        for(RoiTemplate.Roi roi:Arrays.asList(null,new RoiTemplate.Roi(0,0,321,48),new RoiTemplate.Roi(-1,0,1,1),
                new RoiTemplate.Roi(0,0,322,48),new RoiTemplate.Roi(1,1,1,2)))
            refused(()->OcrLine.prepare(image,roi,()->true));
        assertEquals(0,image.reads);refused(()->OcrLine.prepare(new Image(8193,1),new RoiTemplate.Roi(0,0,1,1),()->true));
        refused(()->OcrLine.prepare(null,new RoiTemplate.Roi(0,0,1,1),()->true));
    }
    @Test public void transparentOrRevokedSourceNeverReturnsPartialTensor(){
        Image transparent=new Image(1,1){@Override int pixel(int x,int y){return 0x00ffffff;}};
        refused(()->OcrLine.prepare(transparent,new RoiTemplate.Roi(0,0,1,1),()->true));
        Image revoked=new Image(1,1){@Override public void read(int[] row,int l,int y,int n){super.read(row,l,y,n);current=false;}};
        refused(()->OcrLine.prepare(revoked,new RoiTemplate.Roi(0,0,1,1),()->revoked.current));
        assertEquals(1,revoked.reads);
    }
    @Test public void interruptionIsPreservedAndRefusesBeforeReading(){
        Image image=new Image(1,1);Thread.currentThread().interrupt();
        try{refused(()->OcrLine.prepare(image,new RoiTemplate.Roi(0,0,1,1),()->true));assertTrue(Thread.currentThread().isInterrupted());assertEquals(0,image.reads);}
        finally{Thread.interrupted();}
    }
    private static String[] dictionary(){String[] d=new String[OcrLine.CLASSES];Arrays.fill(d,"字");d[0]="";d[1]="A";d[2]="🛅";d[d.length-1]=" ";return d;}
    private static float[][] output(){float[][] out=new float[40][OcrLine.CLASSES];for(float[] row:out)row[0]=1;return out;}
    private static void symbol(float[][] out,int t,int index,float score){Arrays.fill(out[t],0);out[t][index]=score;out[t][index==0?1:0]=1-score;}
    @Test public void ctcCollapsesConsecutiveRepeatsButBlankSeparatesThemAndSpaceSurvives(){
        float[][] out=output();symbol(out,0,1,.9f);symbol(out,1,1,.8f);symbol(out,3,1,.7f);symbol(out,4,2,.8f);symbol(out,5,OcrLine.CLASSES-1,.8f);
        OcrLine.Text result=OcrLine.decode(out,dictionary(),()->true);assertEquals("AA🛅 ",result.value);assertEquals(.8f,result.confidence,.000001f);
    }
    @Test public void blankOnlyIsCompletedEmptyTextNotAnAdDecision(){
        OcrLine.Text result=OcrLine.decode(output(),dictionary(),()->true);assertEquals("",result.value);assertEquals(0,result.confidence,0);
    }
    @Test public void invalidProbabilityAtAnyLaterStepDiscardsAllPriorText(){
        for(float invalid:new float[]{Float.NaN,Float.POSITIVE_INFINITY,-.1f,1.1f}){
            float[][] out=output();symbol(out,0,1,.9f);out[39][22]=invalid;
            refused(()->OcrLine.decode(out,dictionary(),()->true));
        }
        float[][] zero=output();Arrays.fill(zero[39],0);refused(()->OcrLine.decode(zero,dictionary(),()->true));
    }
    @Test public void wrongOutputShapeOrDictionaryRefuses(){
        refused(()->OcrLine.decode(new float[39][],dictionary(),()->true));
        float[][] out=output();out[39]=new float[10];refused(()->OcrLine.decode(out,dictionary(),()->true));
        refused(()->OcrLine.decode(output(),new String[1],()->true));
    }
    @Test public void dictionaryPreservesExactIndicesIncludingSupplementaryCharacters(){
        String[] characters=new String[OcrLine.CLASSES-2];Arrays.fill(characters,"字");characters[1]="🛅";
        String raw=String.join("\n",characters);String[] d=OcrLine.dictionary(raw);
        assertEquals(OcrLine.CLASSES,d.length);assertEquals("",d[0]);assertEquals("🛅",d[2]);assertEquals(" ",d[d.length-1]);
        refused(()->OcrLine.dictionary(raw+"\n"));refused(()->OcrLine.dictionary(null));refused(()->OcrLine.dictionary("A"));
    }
    @Test public void decodeCancellationNeverReturnsPrefix(){
        int[] calls={0};float[][] out=output();symbol(out,0,1,.9f);
        refused(()->OcrLine.decode(out,dictionary(),()->++calls[0]<4));
    }
}
