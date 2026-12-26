package ink.suibi.ui;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Pictures;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** A session owns all private previews. No image paths, disk cache or lasting gallery grants. */
public final class Photos extends Ui {
  public static final int REQUEST=43;
  private final Executor worker;
  private final Pictures store;
  private final Handler ui=new Handler(Looper.getMainLooper());
  private final View progress;
  private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(
        (int)Math.min(24L<<20,Runtime.getRuntime().maxMemory()/7)) {
    @Override protected int sizeOf(String key,Bitmap image){return image.getAllocationByteCount();}
  };
  private final Map<String,Set<View>> waiting=new HashMap<>();
  private final Set<String> broken=new HashSet<>();
  private Consumer<Uri> next;
  private volatile boolean closed;

  public Photos(Activity a,Executor worker,Pictures store,View progress){
    super(a);this.worker=worker;this.store=store;this.progress=progress;
  }

  /** Newly selected artwork can be previewed and cancelled before a vault write. */
  public static final class Prepared {
    public final Bitmap preview;
    private final byte[] encoded;
    private UUID saved;
    Prepared(Bitmap preview,byte[] encoded){this.preview=preview;this.encoded=encoded;}
    public UUID save(Pictures store,UUID space)throws IOException{
      if(saved==null) saved=store.putPicture(space,encoded);
      if(!store.belongs(space,saved))throw new IOException("Wrong scope");
      return saved;
    }
  }

  public void choose(View origin,int limit,Consumer<Prepared> done){
    if(closed||next!=null||progress.getVisibility()==View.VISIBLE)return;
    hideIme();
    next=uri->{
      progress.setVisibility(View.VISIBLE);
      worker.execute(()->{
        if(closed)return;
        Prepared selection=null;
        try {selection=prepare(a.getContentResolver(),uri,limit);}
        catch(IOException|RuntimeException|OutOfMemoryError error){ /* invalid or too large */ }
        Prepared result=selection;
        ui.post(()->{
          if(closed)return;
          progress.setVisibility(View.GONE);
          if(!origin.isAttachedToWindow())return;
          if(result==null)toast("无法读取这张图片，请选择其他本机图片");
          else done.accept(result);
        });
      });
    };
    Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
    try{a.startActivityForResult(picker,REQUEST);}
    catch(ActivityNotFoundException|SecurityException e){next=null;toast("系统图片选择器不可用");}
  }

  public void result(Uri uri){
    Consumer<Uri> use=next;
    next=null;
    if(!closed && use!=null && uri!=null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()))
      use.accept(uri);
  }

  private static InputStream stream(ContentResolver resolver, Uri uri)throws IOException{
    InputStream in=resolver.openInputStream(uri);
    if(in==null)throw new IOException("Missing image");
    return in;
  }

  private static int sample(int w,int h,int limit) throws IOException{
    if(w<=0||h<=0||w>100000||h>100000)throw new IOException("Invalid dimensions");
    int s=1;
    while(Math.max(w,h)/s>limit*1.5f || (long)w*h/s/s>4500000L)s*=2;
    return s;
  }

  private static Matrix rotation(int orientation){
    Matrix m=new Matrix();
    switch(orientation){
      case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.setScale(-1,1); break;
      case ExifInterface.ORIENTATION_ROTATE_180:m.setRotate(180);break;
      case ExifInterface.ORIENTATION_FLIP_VERTICAL:m.setScale(1,-1);break;
      case ExifInterface.ORIENTATION_TRANSPOSE:m.setRotate(90);m.postScale(-1,1);break;
      case ExifInterface.ORIENTATION_ROTATE_90:m.setRotate(90);break;
      case ExifInterface.ORIENTATION_TRANSVERSE:m.setRotate(270);m.postScale(-1,1);break;
      case ExifInterface.ORIENTATION_ROTATE_270:m.setRotate(270);break;
    }
    return m;
  }

  /** Decode sampled pixels, orient, and re-encode without EXIF or the source URI. */
  private static Prepared prepare(ContentResolver resolver,Uri uri,int limit)throws IOException{
    BitmapFactory.Options options=new BitmapFactory.Options();
    options.inJustDecodeBounds=true;
    try(InputStream in=stream(resolver,uri)){BitmapFactory.decodeStream(in,null,options);}
    options.inSampleSize=sample(options.outWidth,options.outHeight,limit);
    options.inJustDecodeBounds=false;
    int orientation=ExifInterface.ORIENTATION_NORMAL;
    try(InputStream in=stream(resolver,uri)){
      orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,orientation);
    }catch(IOException|IllegalArgumentException ignored){ /* format without readable EXIF */ }
    Bitmap raw;
    try(InputStream in=stream(resolver,uri)){raw=BitmapFactory.decodeStream(in,null,options);}
    if(raw==null)throw new IOException("Unreadable image");
    Matrix transform=rotation(orientation);
    float factor=Math.min(1f,(float)limit/Math.max(raw.getWidth(),raw.getHeight()));
    transform.postScale(factor,factor);
    Bitmap pixels=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),transform,true);
    if(raw!=pixels)raw.recycle();
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    Bitmap.CompressFormat format=pixels.hasAlpha()?Bitmap.CompressFormat.WEBP:Bitmap.CompressFormat.JPEG;
    if(!pixels.compress(format,87,out)||out.size()==0||out.size()>4*1024*1024)
      throw new IOException("Encoding failed");
    float scale=Math.min(1f,600f/Math.max(pixels.getWidth(),pixels.getHeight()));
    Bitmap preview=Bitmap.createScaledBitmap(pixels,Math.max(1,Math.round(pixels.getWidth()*scale)),
      Math.max(1,Math.round(pixels.getHeight()*scale)),true);
    if(pixels!=preview)pixels.recycle();
    return new Prepared(preview,out.toByteArray());
  }

  private Bitmap decode(UUID space,UUID id,int size) throws IOException {
    byte[] encoded=store.picture(space,id);
    try{
      BitmapFactory.Options opt=new BitmapFactory.Options();
      opt.inJustDecodeBounds=true;
      BitmapFactory.decodeByteArray(encoded,0,encoded.length,opt);
      opt.inSampleSize=sample(opt.outWidth,opt.outHeight,size);
      // Keep a few visible images in the cache even on low-memory phones.
      long bytes=(long)opt.outWidth*opt.outHeight*4;
      while(bytes/opt.inSampleSize/opt.inSampleSize>cache.maxSize()/3)
        opt.inSampleSize*=2;
      opt.inJustDecodeBounds=false;
      return BitmapFactory.decodeByteArray(encoded,0,encoded.length,opt);
    }finally{Arrays.fill(encoded,(byte)0);}
  }

  // Decode only when the surface is drawn. Combine concurrent requests for the same size.
  Bitmap load(View target,UUID space,UUID id,int size){
    if(closed)return null;
    String key=space+"/"+id+"/"+size;
    Bitmap hit=cache.get(key);
    if(hit!=null||broken.contains(key))return hit;
    Set<View> pending=waiting.get(key);
    if(pending!=null){pending.add(target);return null;}
    Set<View> targets=new HashSet<>();
    targets.add(target);
    waiting.put(key,targets);
    worker.execute(()->{
      if(closed)return;
      Bitmap bitmap=null;
      try{bitmap=decode(space,id,size);}
      catch(IOException|RuntimeException|OutOfMemoryError ignored){}
      Bitmap ready=bitmap;
      ui.post(()->{
        if(closed)return;
        if(ready!=null) cache.put(key,ready);
        else{
          broken.add(key);
          toast("图片暂时无法显示，请检查随笔库的读取权限");
        }
        for(View v:waiting.remove(key))v.invalidate();
      });
    });
    return null;
  }

  public View tile(UUID space,UUID id,int size,int radius,boolean crop){
    View tile=new View(a){
      final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
      @Override protected void onDraw(Canvas canvas){
        Bitmap photo=load(this,space,id,size);
        if(photo!=null)drawBitmap(canvas,paint,photo,new RectF(0,0,getWidth(),getHeight()),crop);
      }
    };
    tile.setBackground(shape(SOFT,0,radius));
    tile.setClipToOutline(true);
    tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    return tile;
  }

  static void drawBitmap(Canvas canvas,Paint paint,Bitmap bitmap,RectF bounds,boolean crop){
    float sx=bounds.width()/bitmap.getWidth(),sy=bounds.height()/bitmap.getHeight();
    float scale=crop?Math.max(sx,sy):Math.min(sx,sy);
    float w=bitmap.getWidth()*scale/2,h=bitmap.getHeight()*scale/2;
    float x=bounds.centerX(),y=bounds.centerY();
    canvas.save();
    canvas.clipRect(bounds);
    canvas.drawBitmap(bitmap,null,new RectF(x-w,y-h,x+w,y+h),paint);
    canvas.restore();
  }

  public void clear(){
    closed=true;
    next=null;
    cache.evictAll();
    waiting.clear();
    broken.clear();
    progress.setVisibility(View.GONE);
  }
}
