package es.cinemazero;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import static es.cinemazero.CinemaUiFactory.*;

/** Settings presentation and category navigation. Room access is supplied through explicit actions. */
final class CinemaSettingsView {
    interface Actions {
        String currentRoomUrl();
        String ownerRoomUrl();
        boolean isActiveRoom();
        void showSession(int step);
        void withReachableRoom(Runnable action);
        void openEcosystem();
        void shareTabletLink();
        void openTabletCompanion();
        void scrollToTop();
    }
    private final Activity activity;
    private final CinemaUiFactory design;
    private final Actions actions;
    private LinearLayout optionsHub,optionsDetailHost;
    private LinearLayout[] optionsPanels;
    private Button tvDiscoveryButton;
    private int currentCategory=-1;
    CinemaSettingsView(Activity activity,CinemaUiFactory design,Actions actions){
        this.activity=activity;this.design=design;this.actions=actions;
    }
    private int dp(float v){return design.dp(v);}
    private TextView text(String content,int size,int color){return design.text(content,size,color);}
    private Button button(String title){return design.button(title);}
    private TextView kicker(String label){return design.kicker(label);}
    private TextView headline(String label,int size){return design.headline(label,size);}
    private void gap(LinearLayout parent,int amount){design.gap(parent,amount);}
    private LinearLayout panel(LinearLayout parent){return design.panel(parent);}
    private void addButton(LinearLayout card,Button b,boolean accent){design.addButton(card,b,accent);}
    private LinearLayout actionTile(int vector,String title,String description,int accent,Runnable action){return design.actionTile(vector,title,description,accent,action);}
    private void sectionLead(LinearLayout parent,int art,String overline,String title,String subtitle,int accent){design.sectionLead(parent,art,overline,title,subtitle,accent);}
    private void tilePair(LinearLayout parent,LinearLayout first,LinearLayout second){design.tilePair(parent,first,second);}
    int category(){return currentCategory;}
    Button discoveryButton(){return tvDiscoveryButton;}
    void showCategory(int category){
        if(optionsPanels==null||optionsHub==null||optionsDetailHost==null)return;
        if(category < -1 || category >= optionsPanels.length)return;
        currentCategory=category;
        optionsHub.setVisibility(category<0?View.VISIBLE:View.GONE);
        optionsDetailHost.setVisibility(category>=0?View.VISIBLE:View.GONE);
        for(int i=0;i<optionsPanels.length;i++)
            optionsPanels[i].setVisibility(i==category?View.VISIBLE:View.GONE);
        actions.scrollToTop();
    }
    void build(LinearLayout optionsPage){
        LinearLayout net=panel(optionsPage);
        sectionLead(net,R.drawable.cz_art_wifi,"CONEXIÓN LOCAL",
            "Wi-Fi y punto de acceso","Conecta tus dispositivos a la misma red para compartir.",CZ_ACCENT);
        Button hotspot=button("⌁  Abrir ajustes de punto de acceso");
        addButton(net,hotspot,false);
        hotspot.setOnClickListener(v->{
            try{activity.startActivity(new Intent("android.settings.TETHER_SETTINGS"));}
            catch(Exception e){activity.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));}
        });
        net.addView(text("MP4/HLS: solo el anfitrión necesita Internet. YouTube: el invitado debe poder acceder a YouTube mediante el hotspot del anfitrión. No sirve una Wi-Fi sin salida exterior.",12,CZ_MUTED));
        Button tvMode=button("▣  Abrir receptor para tablet o TV");
        addButton(net,tvMode,false);
        tvMode.setOnClickListener(v->{
            Intent guest=new Intent(activity,TvRoomActivity.class);
            String invite=actions.currentRoomUrl();
            if(invite!=null)guest.setData(Uri.parse(invite));
            activity.startActivity(guest);
        });
        tvDiscoveryButton=button("📺 Hacer visible esta sala para Android TV (5 min)");
        addButton(net,tvDiscoveryButton,false);
        tvDiscoveryButton.setOnClickListener(v->{
            if(!actions.isActiveRoom()){
                CinemaNotice.makeText(activity,"Primero inicia tu sala.",Toast.LENGTH_LONG).show();return;
            }
            long expires=SessionVault.preferences(activity).getLong("tvDiscoverUntil",0);
            boolean enable=expires<=System.currentTimeMillis();
            Intent action=new Intent(activity,ShareService.class)
                .setAction(ShareService.ACTION_TV_DISCOVERY)
                .putExtra(ShareService.EXTRA_TV_VISIBLE,enable);
            activity.startService(action);
            CinemaNotice.makeText(activity,enable?
                "Tu sala será visible en esta Wi-Fi durante cinco minutos. El PIN sigue siendo necesario.":
                "Anuncio de TV desactivado.",Toast.LENGTH_LONG).show();
        });
        TextView tvPrivacy=text("La detección por TV solo se activa durante cinco minutos y nunca publica el PIN. El QR funciona aunque no actives la búsqueda.",12,CZ_MUTED);
        net.addView(tvPrivacy);

        LinearLayout compatibilityPanel=panel(optionsPage);
        sectionLead(compatibilityPanel,R.drawable.cz_art_diagnostics,"FORMATOS Y RENDIMIENTO",
            "Compatibilidad y diagnóstico","Comprueba qué puede reproducir cada dispositivo.",CZ_GOLD);
        compatibilityPanel.addView(text("Vídeos MP4, WebM y archivos compatibles por LAN. HLS/DASH VOD se comparten con segmentos controlados; YouTube utiliza su reproductor oficial. Los DRM y anuncios obligatorios se respetan.",13,CZ_MUTED));
        Button diagnostic=button("↗  Abrir diagnóstico web de mi sala");
        addButton(compatibilityPanel,diagnostic,true);
        diagnostic.setOnClickListener(v->{
            if(actions.ownerRoomUrl()==null){
                CinemaNotice.makeText(activity,"Inicia una sala para consultar su calidad",Toast.LENGTH_SHORT).show();
                actions.showSession(0);return;
            }
            actions.withReachableRoom(()->{
                try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(actions.ownerRoomUrl()+"&view=info")));}
                catch(RuntimeException browserUnavailable){
                    CinemaNotice.makeText(activity,"No se puede abrir el diagnóstico web",Toast.LENGTH_LONG).show();
                }
            });
        });
        compatibilityPanel.addView(text("El panel del navegador permite consultar búfer, resolución, sincronización y estado WebSocket cuando estén disponibles.",12,CZ_MUTED));
        try{
            String installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;
            compatibilityPanel.addView(text("Versión instalada de la APK: "+installed,12,CZ_MUTED));
        }catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        Button lastCrash=button("Copiar diagnóstico del último cierre");
        addButton(compatibilityPanel,lastCrash,false);
        final String previousCrash=CrashDiagnostics.lastReport(activity);
        if(previousCrash.isEmpty()){
            lastCrash.setText("✓ Sin cierres Java registrados");
            lastCrash.setEnabled(false);
        }else{
            lastCrash.setOnClickListener(v->{
                android.content.ClipboardManager clipboard=(android.content.ClipboardManager)
                    activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if(clipboard!=null){
                    clipboard.setPrimaryClip(ClipData.newPlainText(
                        "CINEMA ZERO diagnóstico del cierre",previousCrash));
                    CinemaNotice.makeText(activity,"Diagnóstico copiado · puedes compartirlo con soporte",
                        Toast.LENGTH_LONG).show();
                }
            });
        }
        Button currentDiagnostics=button("Copiar diagnóstico de esta sesión");
        addButton(compatibilityPanel,currentDiagnostics,false);
        currentDiagnostics.setOnClickListener(v->{
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if(clipboard!=null){
                clipboard.setPrimaryClip(ClipData.newPlainText("CINEMA PRO diagnóstico",CrashDiagnostics.nonFatalReport()));
                CinemaNotice.makeText(activity,"Diagnóstico de esta sesión copiado",Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout privacyPanel=panel(optionsPage);
        sectionLead(privacyPanel,R.drawable.cz_art_privacy,"SEGURIDAD DE SALA",
            "Privacidad y permisos","El control de la experiencia está en tus manos.",CZ_MINT);
        privacyPanel.addView(text("Cada sala utiliza una dirección privada y un PIN de seis dígitos. El anfitrión decide quién controla la reproducción, puede expulsar invitados y moderar Sala Viva.",13,CZ_MUTED));
        privacyPanel.addView(text("Los accesos por Wi-Fi son HTTP local: utiliza redes de confianza y evita compartir secretos. La conexión remota requiere HTTPS y un servidor configurado.",12,CZ_MUTED));
        Button privateRoom=button("▶  Revisar PIN e invitaciones");
        addButton(privacyPanel,privateRoom,false);
        privateRoom.setOnClickListener(v->actions.showSession(2));
        Button privacyNotice=button("Aviso de privacidad");
        addButton(privacyPanel,privacyNotice,false);
        TextView privacyDetails=text("Las salas LAN comparten vídeo, estado y chat por HTTP local. Usa una Wi-Fi de confianza. LIVE requiere consentimiento de Android y puedes detenerlo en cualquier momento. El acceso remoto usa señalización HTTPS y WebRTC; el proveedor TURN y el alojamiento pueden procesar metadatos de conexión. El chat remoto es efímero. Las credenciales de recuperación se cifran en este dispositivo. Los diagnósticos son locales y solo los compartes voluntariamente. Puedes gestionar permisos y borrar datos desde Ajustes de Android. Los servicios externos tienen sus propias condiciones.",13,CZ_MUTED);
        privacyDetails.setVisibility(View.GONE);
        privacyPanel.addView(privacyDetails);
        privacyNotice.setOnClickListener(v->{
            boolean expand=privacyDetails.getVisibility()!=View.VISIBLE;
            privacyDetails.setVisibility(expand?View.VISIBLE:View.GONE);
            privacyNotice.setText(expand?"Ocultar aviso de privacidad":"Aviso de privacidad");
        });
        // LUMEN OPTIONS: an illustrated control center, not endless settings on one page.
        LinearLayout tvPanel=panel(optionsPage);
        sectionLead(tvPanel,R.drawable.cz_art_tv,"SALÓN Y PANTALLAS",
            "Android TV y tablets","Abre el receptor o descubre una sala de confianza.",CZ_MINT);
        for(View control:new View[]{tvMode,tvDiscoveryButton,tvPrivacy})
            moveControl(tvPanel,control);
        Button ecosystemEntry=button("🎛  Abrir mando y continuidad");
        addButton(tvPanel,ecosystemEntry,true);
        ecosystemEntry.setOnClickListener(v->actions.openEcosystem());
        Button tabletInvite=button("▤  Compartir segunda pantalla con tablet");
        addButton(tvPanel,tabletInvite,false);
        tabletInvite.setOnClickListener(v->actions.shareTabletLink());
        Button joinAsTablet=button("▣  Usar este Android como segunda pantalla");
        addButton(tvPanel,joinAsTablet,false);
        joinAsTablet.setOnClickListener(v->actions.openTabletCompanion());
        optionsPanels=new LinearLayout[]{net,tvPanel,compatibilityPanel,privacyPanel};
        optionsHub=new LinearLayout(activity);
        optionsHub.setOrientation(LinearLayout.VERTICAL);
        optionsHub.addView(kicker("AURA · CENTRO DE CONTROL"));
        optionsHub.addView(headline("Todo en su sitio.",26));
        optionsHub.addView(text("Elige qué quieres configurar. Solo verás las opciones de esa sección.",13,CZ_MUTED));
        gap(optionsHub,12);
        tilePair(optionsHub,
            actionTile(R.drawable.cz_art_wifi,"Wi-Fi y red",
                "Conectar móviles sin complicarte.",CZ_ACCENT,()->showCategory(0)),
            actionTile(R.drawable.cz_art_tv,"Android TV",
                "Pantallas, recepción y detección.",CZ_MINT,()->showCategory(1)));
        tilePair(optionsHub,
            actionTile(R.drawable.cz_art_diagnostics,"Diagnóstico",
                "Formatos, señal y rendimiento.",CZ_GOLD,()->showCategory(2)),
            actionTile(R.drawable.cz_art_privacy,"Privacidad",
                "PIN, invitados y seguridad.",CZ_LILAC,()->showCategory(3)));
        Button updates=button("Buscar actualizaciones");
        addButton(optionsHub,updates,false);
        updates.setOnClickListener(v->activity.startActivity(new Intent(activity,CinemaUpdateActivity.class)));
        optionsPage.addView(optionsHub,0,new LinearLayout.LayoutParams(-1,-2));
        optionsDetailHost=new LinearLayout(activity);
        optionsDetailHost.setOrientation(LinearLayout.VERTICAL);
        Button backToHub=button("←  Volver a todas las opciones");
        addButton(optionsDetailHost,backToHub,false);
        backToHub.setOnClickListener(v->showCategory(-1));
        for(LinearLayout section:optionsPanels){
            optionsPage.removeView(section);
            optionsDetailHost.addView(section);
        }
        optionsPage.addView(optionsDetailHost,new LinearLayout.LayoutParams(-1,-2));
        showCategory(-1);

    }

    private void moveControl(LinearLayout target,View control){
        android.view.ViewGroup previous=(android.view.ViewGroup)control.getParent();
        if(previous==null)throw new IllegalStateException("Missing control parent");
        android.view.ViewGroup.LayoutParams old=control.getLayoutParams();
        previous.removeView(control);
        LinearLayout.LayoutParams lp=old instanceof LinearLayout.LayoutParams?
            new LinearLayout.LayoutParams((LinearLayout.LayoutParams)old):
            new LinearLayout.LayoutParams(-1,-2);
        if(lp.bottomMargin==0)lp.bottomMargin=dp(8);
        target.addView(control,lp);
    }
}
