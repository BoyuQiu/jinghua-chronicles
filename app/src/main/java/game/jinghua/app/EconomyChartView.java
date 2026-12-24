package game.jinghua.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import game.jinghua.core.Economy;
import java.util.*;

/** Read-only, native vector trend chart. Partial migration months excluded from GDP comparison. */
public final class EconomyChartView extends View {
    public enum Metric { REAL_GDP, PRICE, UNEMPLOYMENT }
    private final List<Economy.Snapshot> data=new ArrayList<>();
    private final Metric metric;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink=0xff536665,teal=0xff326e61,grid=0xffe0e5df;
    public EconomyChartView(Context context,List<Economy.Snapshot> input,Metric metric){
        super(context);this.metric=metric;
        for(Economy.Snapshot s:input)if(metric!=Metric.REAL_GDP||s.days()==s.month().lengthOfMonth())data.add(s);
        setContentDescription("宏观历史趋势图");
    }
    private float dp(float n){return n*getResources().getDisplayMetrics().density;}
    private double value(Economy.Snapshot s){return switch(metric){
        case REAL_GDP->s.realGdp()/1e10;case PRICE->s.price()/100.0;case UNEMPLOYMENT->s.unemployment();
    };}
    private String fmt(double v){return String.format(Locale.CHINA,"%.1f%s",v,metric==Metric.REAL_GDP?"亿":metric==Metric.UNEMPLOYMENT?"%":"");}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float left=dp(52),right=getWidth()-dp(12),top=dp(12),bottom=getHeight()-dp(24);
        p.setTextSize(dp(10));p.setColor(ink);p.setStyle(Paint.Style.FILL);
        if(data.size()<2){canvas.drawText("至少两期可比数据后显示趋势",dp(10),dp(24),p);return;}
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        for(Economy.Snapshot s:data){double v=value(s);min=Math.min(min,v);max=Math.max(max,v);}
        double margin=Math.max((max-min)*.14,Math.max(Math.abs(max)*.002,.01));min-=margin;max+=margin;
        for(int i=0;i<=3;i++){
            float y=top+(bottom-top)*i/3;p.setColor(grid);p.setStrokeWidth(dp(1));canvas.drawLine(left,y,right,y,p);
            p.setColor(ink);p.setTextSize(dp(10));canvas.drawText(fmt(max-(max-min)*i/3),dp(3),y+dp(4),p);
        }
        Path line=new Path();
        for(int i=0;i<data.size();i++){
            float x=left+(right-left)*i/(data.size()-1);
            float y=(float)(bottom-(value(data.get(i))-min)/(max-min)*(bottom-top));
            if(i==0)line.moveTo(x,y);else line.lineTo(x,y);
        }
        p.setColor(teal);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2.3f));canvas.drawPath(line,p);p.setStyle(Paint.Style.FILL);
        for(int i=0;i<data.size();i++){
            float x=left+(right-left)*i/(data.size()-1);
            float y=(float)(bottom-(value(data.get(i))-min)/(max-min)*(bottom-top));canvas.drawCircle(x,y,dp(2.3f),p);
        }
        p.setColor(ink);String first=data.get(0).month().toString().substring(0,7),last=data.get(data.size()-1).month().toString().substring(0,7);
        canvas.drawText(first,left,bottom+dp(17),p);canvas.drawText(last,right-p.measureText(last),bottom+dp(17),p);
    }
}
