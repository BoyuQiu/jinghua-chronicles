package game.jinghua.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original flat, faceless geometric portrait. No external image assets or textures. */
public final class AvatarView extends View {
    private static final int[] BACK={0xffd6e0db,0xffcdd8e7,0xffe8d8c9,0xffe2dce9,0xffd5e0c8,0xffe5cfd0};
    private static final int[] SKIN={0xffefcfb0,0xffdcb392,0xffbd8e6d,0xffa87453,0xff805943};
    private static final int[] HAIR={0xff302f33,0xff493b36,0xff665043,0xff8b8583};
    private static final int[] CLOTH={0xff315a63,0xff3b4c70,0xff74565d,0xff526646,0xff7b6652,0xff555967};
    private final int background,skin,hair,cloth,style;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public AvatarView(Context context,long seed,long personId){
        super(context);
        java.util.Random random=new java.util.Random(seed ^ (personId*0x9e3779b97f4a7c15L));
        background=BACK[random.nextInt(BACK.length)];skin=SKIN[random.nextInt(SKIN.length)];
        hair=HAIR[random.nextInt(HAIR.length)];cloth=CLOTH[random.nextInt(CLOTH.length)];
        style=random.nextInt(4);
        setContentDescription("纯色无面人物头像");
    }
    private void rectangle(Canvas c,float l,float t,float r,float b,int color){paint.setColor(color);c.drawRect(l,t,r,b,paint);}
    private void oval(Canvas c,float l,float t,float r,float b,int color){paint.setColor(color);c.drawOval(l,t,r,b,paint);}
    private void polygon(Canvas c,int color,float... xy){
        paint.setColor(color);Path p=new Path();p.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);p.close();c.drawPath(p,paint);
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);int state=canvas.save();float size=Math.min(getWidth(),getHeight());
        canvas.translate((getWidth()-size)/2,(getHeight()-size)/2);canvas.scale(size/96f,size/96f);
        paint.setColor(background);canvas.drawRoundRect(0,0,96,96,9,9,paint);
        canvas.clipRect(3,3,93,93);
        // Flat hair silhouette, neck, geometric shoulder and featureless face.
        if(style==1||style==3)oval(canvas,23,12,73,76,hair);
        polygon(canvas,cloth,5,93,10,78,27,69,69,69,86,78,91,93);
        rectangle(canvas,39,59,57,75,skin);
        polygon(canvas,0xfff4f0e9,32,71,48,83,64,71,57,67,48,74,39,67);
        paint.setColor(skin);canvas.drawRoundRect(29,21,67,67,15,15,paint);
        if(style==0){polygon(canvas,hair,28,39,28,22,35,14,55,12,68,22,68,32,46,23,35,35);}
        else if(style==1){polygon(canvas,hair,25,48,24,26,33,15,51,12,69,21,72,48,65,38,55,24,39,30,31,42);}
        else if(style==2){oval(canvas,28,13,68,36,hair);rectangle(canvas,29,29,34,44,hair);rectangle(canvas,63,28,68,41,hair);}
        else{polygon(canvas,hair,25,50,26,24,38,13,60,14,71,27,71,51,64,42,63,26,44,30,32,40);}
        // Intentionally no eyes, nose, mouth, eyebrows, gradient or shadows.
        canvas.restoreToCount(state);
    }
}
