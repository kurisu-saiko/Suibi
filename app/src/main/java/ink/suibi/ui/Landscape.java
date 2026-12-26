package ink.suibi.ui;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** Procedural ink landscape. Pure Canvas paths, no network or bitmap assets. */
public final class Landscape extends View {
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final int seed;
  private final boolean vignette;
  private final Palette palette;
  private final int[] ridges = {0xff854623,0xff78534e,0xff926544,0xff846941,0xff8d5841};

  public Landscape(Context ctx, int seed, boolean vignette) {
    this(ctx,seed,vignette,Palette.current(ctx));
  }
  public Landscape(Context ctx,int seed,boolean vignette,Palette palette) {
    super(ctx);
    this.palette=palette;
    this.seed = seed;
    this.vignette = vignette;
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  private int color(int tint, float value) {
    int sheet = palette.paper;
    return Color.rgb(
        (int) (Color.red(sheet) + (Color.red(tint) - Color.red(sheet)) * value),
        (int) (Color.green(sheet) + (Color.green(tint) - Color.green(sheet)) * value),
        (int) (Color.blue(sheet) + (Color.blue(tint) - Color.blue(sheet)) * value));
  }

  private void wash(int tint, float start, float end, float y1, float y2) {
    p.setStyle(Paint.Style.FILL);
    p.setShader(
        new LinearGradient(
            0, y1, 0, y2, color(tint, start), color(tint, end), Shader.TileMode.CLAMP));
  }

  private void ridge(
      Canvas canvas, Random random, float[] heights, int tint, float alpha, float base) {
    Path path = new Path();
    path.moveTo(-1, base);
    float drift = 0;
    for (int x = 0; x <= 360; x++) {
      float at = x / 360f * (heights.length - 1);
      int i = Math.min((int) at, heights.length - 2);
      float t = at - i;
      drift = drift * .85f + (random.nextFloat() - .5f) * 2.2f;
      float y = heights[i] * (1 - t) + heights[i + 1] * t + drift;
      path.lineTo(x, y);
    }
    path.lineTo(361, base);
    path.close();
    wash(tint, alpha, alpha * .12f, base - 65, base);
    canvas.drawPath(path, p);
  }

  private void pine(Canvas c, Random r, float x, float y, float h, int color) {
    p.setShader(null);
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    c.drawRect(x - h * .013f, y - h, x + h * .013f, y, p);
    for (int i = 0; i < 9; i++) {
      float top = y - h + i * h * .077f;
      float span = h * (.035f + i * .016f);
      Path twig = new Path();
      twig.moveTo(x, top - h * .09f);
      for (int j = 0; j <= 10; j++) {
        float k = j / 5f - 1;
        twig.lineTo(x + k * span, top + (Math.abs(k) * .09f + r.nextFloat() * .045f) * h);
      }
      twig.close();
      c.drawPath(twig, p);
    }
  }

  private void gradient(Canvas c,float top,float bottom,int... colors){
    p.setStyle(Paint.Style.FILL);
    p.setShader(new LinearGradient(0,top,0,bottom,colors,null,Shader.TileMode.CLAMP));
    c.drawRect(0,top,360,bottom,p);
    p.setShader(null);
  }

  private void sky(Canvas c,Random r,boolean stars) {
    gradient(c,0,208,palette.paper,stars?0xff343465:0xff155487,
        stars?0xff966b9c:0xff74cdf1,palette.paper);
    float x=228+r.nextInt(56);
    if(stars){
      c.save();
      c.rotate(-32,192,96);
      c.scale(1,.19f,192,96);
      p.setShader(new RadialGradient(192,96,222,0x85c18bf7,0x006e64f4,Shader.TileMode.CLAMP));
      c.drawCircle(192,96,222,p);
      p.setShader(null);
      c.restore();
      for(int i=0;i<620;i++){
        float px=r.nextFloat()*360;
        float py=i<200?r.nextFloat()*158:(float)(218-.62f*px+r.nextGaussian()*13);
        p.setColor(Color.argb(60+r.nextInt(196),222+r.nextInt(34),220+r.nextInt(36),255));
        c.drawCircle(px,py,i%23==0?1.15f:r.nextFloat()*.74f+.2f,p);
        if(i%53==0){
          c.drawRect(px-.38f,py-3,px+.38f,py+3,p);
          c.drawRect(px-2,py-.38f,px+2,py+.38f,p);
        }
      }
      p.setShader(new LinearGradient(159,71,215,39,0xffeeeaff,0x00eeeaff,Shader.TileMode.CLAMP));
      p.setStrokeWidth(1.1f);
      c.drawLine(159,71,215,39,p);
      p.setShader(null);
      p.setColor(0xfff6eeff);
      c.drawCircle(x,67,14,p);
      ridge(c,r,new float[]{155,142,121,134,115,124,96,117,106,132,123,130,95,101,73},0xff1b1840,1,174);
      ridge(c,r,new float[]{137,149,147,157,143,162,145,159,155,126,132,116,128,111,115},0xff383058,.9f,208);
      for(int i=0;i<36;i++){
        float px=260+r.nextFloat()*105;
        pine(c,r,px,166-(px-260)*.45f,7+r.nextFloat()*25,palette.paper);
      }
    }else{
      p.setColor(0xfffff3cd);
      c.drawCircle(x,94,20,p);
      p.setColor(0x86d5f3ff);
      for(int i=0;i<9;i++){
        float px=r.nextFloat()*355,py=r.nextFloat()*54+52;
        c.drawOval(px,py,px+18+r.nextFloat()*48,py+1+r.nextFloat()*2,p);
      }
      ridge(c,r,new float[]{132,110,107,129,121,125,131,130,130,131,123,117,121,111,102},0xff356697,.8f,141);
      gradient(c,129,208,0xff4db6d9,0xff1879ae,0xff084875,palette.paper);
      for(int i=0;i<195;i++){
        float y=129+r.nextFloat()*64;
        float px=i<95?r.nextFloat()*349:x+(float)r.nextGaussian()*(y-104)*.36f;
        p.setColor(i<95?0x559cdfef:0x90fff3cd);
        c.drawRoundRect(px,y,px+1+r.nextFloat()*14,y+.4f+(y-129)*.013f,1,1,p);
      }
      p.setColor(0xffeaf9ff);
      Path sail=new Path();
      sail.moveTo(189,152);sail.lineTo(189,124);sail.lineTo(176,152);sail.close();
      sail.moveTo(191,152);sail.lineTo(191,135);sail.lineTo(200,152);sail.close();
      c.drawPath(sail,p);
      c.drawRoundRect(175,154,201,157,2,2,p);
    }
    gradient(c,169,208,Ui.alpha(palette.paper,0),palette.paper);
    if(vignette){
      p.setShader(new LinearGradient(0,0,155,0,palette.card,Ui.alpha(palette.card,0),Shader.TileMode.CLAMP));
      c.drawRect(0,0,155,208,p);
      p.setShader(null);
    }
  }

  @Override
  protected void onDraw(Canvas c) {
    Random rng = new Random(seed * 731L + 97);
    int tint = ridges[Math.floorMod(seed, ridges.length)];
    c.save();
    c.scale(getWidth() / 360f, getHeight() / 208f);
    if (vignette) {
      c.scale(1.28f, 1.2f, 340, 154);
    }
    if(palette.dark){
      sky(c,rng,palette==Palette.GALAXY);
      c.restore();
      return;
    }
    gradient(c,0,208,palette.paper,0xffffe7b8,palette.paper);
    float cx = 241 + (vignette ? rng.nextInt(39) : 12);
    p.setColor(0xffdf8660);
    p.setStyle(Paint.Style.FILL);
    p.setShader(null);
    c.drawCircle(cx, 71, vignette ? 18 : 20, p);
    ridge(
        c,
        rng,
        new float[] {118, 112, 115, 106, 114, 98, 103, 85, 95, 69, 77, 49, 65, 50},
        tint,
        .22f,
        145);
    ridge(
        c,
        rng,
        new float[] {101, 108, 125, 118, 129, 115, 104, 112, 90, 83, 90, 71, 80, 64, 72, 58},
        tint,
        .37f,
        155);
    ridge(
        c,
        rng,
        new float[] {143, 128, 117, 123, 116, 132, 127, 139, 123, 111, 120, 98, 104, 92, 76},
        tint,
        .52f,
        166);
    wash(tint, .16f, 0, 146, 207);
    c.drawRect(0, 145, 360, 208, p);
    p.setShader(null);
    for (int i = 0; i < 88; i++) {
      float y = 146 + rng.nextFloat() * 47;
      float x = rng.nextFloat() * 360;
      p.setColor(color(tint, .06f + rng.nextFloat() * .14f));
      c.drawRect(x, y, x + 2 + rng.nextFloat() * 23, y + .3f + rng.nextFloat() * .42f, p);
    }
    ridge(
        c,
        rng,
        new float[] {182, 185, 189, 181, 188, 183, 177, 170, 167, 155, 147, 144, 123, 130, 110},
        tint,
        .88f,
        183);
    for (int i = 0; i < 64; i++) {
      float x = 250 + rng.nextFloat() * 115;
      float ground = 155 - (x - 250) * .28f;
      pine(
          c,
          rng,
          x,
          ground + 6,
          3 + rng.nextFloat() * ((x - 250) * .16f + 5),
          color(tint, .57f + rng.nextFloat() * .34f));
    }
    ridge(
        c,
        rng,
        new float[] {119, 131, 142, 146, 168, 171, 179, 197, 198, 205, 206, 211, 217, 210, 207},
        tint,
        1,
        195);
    for (int i = 0; i < 52; i++) {
      float x = rng.nextFloat() * 112;
      pine(
          c,
          rng,
          x,
          122 + x * .39f,
          7 + rng.nextFloat() * (34 - x * .25f),
          color(tint, .52f + rng.nextFloat() * .48f));
    }
    pine(c, rng, 17, 144, 76, color(tint, 1.1f));
    pine(c, rng, 35, 146, 52, color(tint, 1.02f));
    pine(c, rng, 62, 150, 38, color(tint, .96f));
    p.setShader(new LinearGradient(0, 163, 0, 202, Ui.alpha(palette.paper,0), palette.paper, Shader.TileMode.CLAMP));
    c.drawRect(0, 162, 360, 209, p);
    p.setShader(null);
    p.setStyle(Paint.Style.STROKE);
    p.setColor(color(tint, 1.16f));
    p.setStrokeWidth(1.15f);
    p.setStrokeCap(Paint.Cap.ROUND);
    for (int i = 0; i < 3; i++) {
      float x = 172 + i * 15, y = 54 - (i % 2) * 8 - i * 3;
      Path b = new Path();
      b.moveTo(x - 5, y - 2);
      b.quadTo(x - 2, y - 2, x, y + 1.5f);
      b.quadTo(x + 1, y - 1, x + 4.5f, y - 3);
      c.drawPath(b, p);
    }
    // Single small boat in the bright stretch of water.
    p.setStyle(Paint.Style.FILL);
    Path boat = new Path();
    boat.moveTo(171, 160);
    boat.quadTo(183, 162, 196, 159);
    boat.lineTo(191, 163);
    boat.lineTo(176, 163);
    boat.close();
    c.drawPath(boat, p);
    c.drawCircle(184, 155, 1.3f, p);
    c.drawRect(182.8f, 156, 185, 161, p);
    c.drawLine(180, 155, 192, 164, p);
    if (vignette) {
      p.setShader(new LinearGradient(0, 0, 168, 0, palette.paper, Ui.alpha(palette.paper,0), Shader.TileMode.CLAMP));
      c.drawRect(0, 0, 169, 208, p);
      p.setShader(null);
    }
    c.restore();
  }
}
