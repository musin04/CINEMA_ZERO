package es.cinemazero;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Imperial navigation popup: view construction, actions and dismissal lifetime. */
final class CinemaNavigationMenu {
    private final Activity activity;
    private final CinemaUiFactory design;
    private final IntSupplier currentTab;
    private final Supplier<String> roomUrl;
    private final IntConsumer tab,session,options;
    CinemaNavigationMenu(Activity activity,CinemaUiFactory design,IntSupplier currentTab,
            Supplier<String> roomUrl,IntConsumer tab,IntConsumer session,IntConsumer options){
        this.activity=activity;this.design=design;this.currentTab=currentTab;this.roomUrl=roomUrl;
        this.tab=tab;this.session=session;this.options=options;
    }
    private int dp(float value){return design.dp(value);}
    private TextView text(String value,int size,int color){return design.text(value,size,color);}
    private android.graphics.drawable.GradientDrawable gradient(int[] colors,int radius,int border){return design.gradient(colors,radius,border);}
    private android.graphics.drawable.GradientDrawable rounded(int fill,int border,int radius){return design.rounded(fill,border,radius);}
    private static final int CZ_TEXT=CinemaUiFactory.CZ_TEXT;
    private PopupWindow navigationMenu;
    void openNavigationMenu(View anchor){
        if(activity.isFinishing()||activity.isDestroyed()||!anchor.isAttachedToWindow())return;
        if(navigationMenu!=null&&navigationMenu.isShowing()){navigationMenu.dismiss();return;}
        LinearLayout menu=new LinearLayout(activity);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(8),dp(7),dp(8),dp(9));
        menu.setBackground(gradient(new int[]{0xff211638,0xff14102E,0xff0C0918},18,0xff7650A1));
        ScrollView scroll=new ScrollView(activity);
        scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(menu,new ScrollView.LayoutParams(-1,-2));
        int width=Math.min(dp(320),activity.getResources().getDisplayMetrics().widthPixels-dp(24));
        PopupWindow popup=new PopupWindow(scroll,width,-2,true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);popup.setElevation(dp(14));
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setAnimationStyle(CinemaMotion.enabled()?R.style.CinemaObsidianDialogAnimation:0);
        navigationMenu=popup;
        anchor.setSelected(true);
        anchor.setBackground(gradient(new int[]{0xff57347A,0xff2C1A43},28,0));
        popup.setOnDismissListener(()->{if(navigationMenu==popup)navigationMenu=null;
            anchor.setSelected(false);anchor.setBackground(null);});
        addNavigationMenuRow(menu,popup,R.drawable.cz_pro_mark,"Cinema Pro",()->tab.accept(0));
        LinearLayout productRow=(LinearLayout)menu.getChildAt(menu.getChildCount()-1);
        TextView proBadge=text("PRO",10,CZ_TEXT);proBadge.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        proBadge.setGravity(Gravity.CENTER);proBadge.setPadding(dp(8),dp(4),dp(8),dp(4));
        proBadge.setBackground(gradient(new int[]{0xffC17DFF,0xff8D3BDF},14,0));
        proBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);productRow.addView(proBadge);
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_home,"Inicio",()->tab.accept(0));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_room,"Mis salas",()->tab.accept(1));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_folder,"Explorar contenido",()->session.accept(0));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_activity,"Actividad",()->tab.accept(2));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_privacy,"Configuración",()->{tab.accept(3);options.accept(-1);});
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_diagnostics,"Ayuda y soporte",()->new CinemaDialog.Builder(activity)
            .setTitle("Ayuda y soporte")
            .setMessage("Para ver juntos: elige un vídeo, crea la sala y comparte el enlace o QR. Los invitados de una sala local deben estar en la misma Wi-Fi. LIVE Share requiere permiso de captura de Android. Puedes consultar los diagnósticos desde Perfil.")
            .setNegativeButton("Cerrar",null).setPositiveButton("Diagnóstico",(dialog,which)->{tab.accept(3);options.accept(2);}).show());
        View divider=new View(activity);divider.setBackgroundColor(0xff564064);
        LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(1));
        line.setMargins(dp(9),dp(6),dp(9),dp(6));menu.addView(divider,line);
        LinearLayout shortcuts=new LinearLayout(activity);
        shortcuts.setOrientation(LinearLayout.VERTICAL);shortcuts.setVisibility(View.GONE);
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_activity,"Accesos rápidos",()->{
            boolean expanded=shortcuts.getVisibility()!=View.VISIBLE;
            CinemaMotion.visible(shortcuts,expanded);
            sizeNavigationPopup(anchor,menu,popup,width);
            popup.update(width,popup.getHeight());
        },false);
        menu.addView(shortcuts,new LinearLayout.LayoutParams(-1,-2));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_room,"Mis salas",()->tab.accept(1));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_folder,"Elegir contenido",()->session.accept(0));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_live,"Crear o detener sala",()->session.accept(1));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_invite,"Invitar personas",()->session.accept(2));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_activity,"Actividad",()->tab.accept(2));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_tv,"Abrir receptor Android TV",()->{
            Intent guest=new Intent(activity,TvRoomActivity.class);
            if(roomUrl.get()!=null)guest.setData(Uri.parse(roomUrl.get()));
            activity.startActivity(guest);
        });
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_wifi,"Wi-Fi / punto de acceso",()->{
            try{activity.startActivity(new Intent("android.settings.TETHER_SETTINGS"));}
            catch(Exception e){activity.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));}
        });
        sizeNavigationPopup(anchor,menu,popup,width);
        popup.showAsDropDown(anchor,dp(-5),dp(3),Gravity.END);
    }
    private void sizeNavigationPopup(View anchor,LinearLayout menu,PopupWindow popup,int width){
        android.graphics.Rect visible=new android.graphics.Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int maxHeight=Math.max(dp(96),Math.min(dp(450),visible.height()-dp(112)));
        menu.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        popup.setHeight(Math.min(menu.getMeasuredHeight(),maxHeight));
    }
    private void addNavigationMenuRow(LinearLayout parent,PopupWindow popup,int icon,String title,Runnable action){
        addNavigationMenuRow(parent,popup,icon,title,action,true);
    }
    private void addNavigationMenuRow(LinearLayout parent,PopupWindow popup,int icon,String title,Runnable action,boolean dismiss){

        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12),dp(7),dp(10),dp(7));row.setMinimumHeight(dp(48));
        boolean active=(currentTab.getAsInt()==0&&title.equals("Inicio"))||(currentTab.getAsInt()==1&&title.equals("Mis salas"))||(currentTab.getAsInt()==2&&title.equals("Actividad"))||(currentTab.getAsInt()==3&&title.equals("Configuración"));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x55B174FF),active?gradient(new int[]{0xff7434C0,0xff4A208F},10,0xffA86AEF):rounded(Color.TRANSPARENT,0,10),rounded(Color.WHITE,0,10)));
        row.setSelected(active);
        ImageView image=new ImageView(activity);image.setImageResource(icon);
        if(icon!=R.drawable.cz_pro_mark)image.setImageTintList(android.content.res.ColorStateList.valueOf(0xffE4D4F9));
        row.addView(image,new LinearLayout.LayoutParams(dp(22),dp(22)));
        TextView label=text(title,14,CZ_TEXT);label.setPadding(dp(12),0,0,0);
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        row.setContentDescription(title);row.setFocusable(true);row.setClickable(true);
        CinemaMotion.pressFeedback(row);
        row.setOnClickListener(v->{if(dismiss)popup.dismiss();action.run();});
        parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    void close(){if(navigationMenu!=null)navigationMenu.dismiss();}
}
