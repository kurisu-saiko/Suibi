package ink.suibi.ui;

import android.view.*;
import android.widget.*;
import java.util.function.Supplier;

/** Navigation only. Installed on the two browsing screens, never around a text field or slider. */
public final class SectionDrawer extends FrameLayout {
  private final Ui ui;
  private final View content, shade;
  private final Supplier<View> makePanel;
  private View panel;
  private final int slop;
  private float startX,startY,base,position;
  private boolean tracking,dragging,expanded;

  public SectionDrawer(Ui ui,View content,Supplier<View> makePanel){
    super(ui.a);
    this.ui=ui;this.content=content;this.makePanel=makePanel;
    slop=ViewConfiguration.get(getContext()).getScaledTouchSlop();
    addView(content,new LayoutParams(-1,-1));
    shade=new View(getContext());
    shade.setVisibility(GONE);
    shade.setBackgroundColor(0x75040b16);
    shade.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    shade.setOnClickListener(v->close());
    addView(shade,new LayoutParams(-1,-1));
  }

  private int panelWidth(){return Math.min(ui.d(314),Math.round(getWidth()*.82f));}

  private void prepare(){
    if(panel==null){
      panel=makePanel.get();
      panel.setClickable(true);
      panel.setElevation(ui.d(7));
      addView(panel,new LayoutParams(panelWidth(),-1,Gravity.LEFT));
    }
    panel.animate().cancel();
    shade.animate().cancel();
    panel.setVisibility(VISIBLE);
    shade.setVisibility(VISIBLE);
    content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    move(position);
  }

  @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
    super.onSizeChanged(w,h,oldW,oldH);
    if(panel!=null){
      LayoutParams params=(LayoutParams)panel.getLayoutParams();
      params.width=panelWidth();
      panel.setLayoutParams(params);
      move(expanded?1:0);
    }
  }

  private void move(float fraction){
    position=Math.max(0f,Math.min(1f,fraction));
    shade.setAlpha(position);
    panel.setTranslationX((position-1)*panelWidth());
  }

  public void open(){
    prepare();
    settle(true);
  }

  public boolean close(){
    if(panel==null || panel.getVisibility()==GONE)return false;
    settle(false);
    return true;
  }

  private void settle(boolean show){
    expanded=show;
    position=show?1:0;
    shade.animate().alpha(position).setDuration(180).start();
    panel.animate().translationX(show?0:-panelWidth()).setDuration(180)
      .withEndAction(()->{
        if(!expanded&&!dragging){
          shade.setVisibility(GONE);
          panel.setVisibility(GONE);
          content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        }
      }).start();
    if(show)panel.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
  }

  @Override public boolean onInterceptTouchEvent(MotionEvent event){
    switch(event.getActionMasked()){
      case MotionEvent.ACTION_DOWN:
        startX=event.getX();startY=event.getY();base=expanded?1:0;
        dragging=false;
        // Users of system back gestures can begin just inside the reserved edge.
        tracking=expanded||startX<ui.d(86);
        break;
      case MotionEvent.ACTION_MOVE:
        if(!tracking)break;
        float dx=event.getX()-startX,dy=Math.abs(event.getY()-startY);
        if(dy>slop && dy>=Math.abs(dx)){tracking=false;break;}
        if((expanded?-dx:dx)>slop && Math.abs(dx)>1.5f*dy){
          dragging=true;
          prepare();
          move(base+dx/Math.max(1,panelWidth()));
          return true;
        }
        break;
    }
    return false;
  }

  @Override public boolean onTouchEvent(MotionEvent event){
    if(!dragging)return super.onTouchEvent(event);
    int action=event.getActionMasked();
    move(base+(event.getX()-startX)/Math.max(1,panelWidth()));
    if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
      dragging=tracking=false;
      settle(action==MotionEvent.ACTION_CANCEL?base==1:(base==1?position>.72f:position>.28f));
    }
    return true;
  }
}
