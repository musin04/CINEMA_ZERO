package es.cinemazero;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Build;
import android.view.*;
import android.widget.*;
import static es.cinemazero.CinemaUiFactory.*;

/** Home-only Imperial view construction. No room, service or playback state is stored here. */
final class CinemaHomeView {
    interface Actions {
        void showTab(int selected);
        void showSession(int step);
        void showOneTapSources();
        boolean isActiveRoom();
        void openSalaViva();
        void openEcosystem();
        void startOneTap();
        void startGuidedScreenShare();
        void quickSource(int mode);
        void joinTv();
    }
    static final class Feature {
        final LinearLayout root,continueCard;
        final TextView continueTitle,continueState,beginnerHelp;
        final Button primary;
        Feature(LinearLayout root,LinearLayout continueCard,TextView continueTitle,
                TextView continueState,TextView beginnerHelp,Button primary){
            this.root=root;this.continueCard=continueCard;this.continueTitle=continueTitle;
            this.continueState=continueState;this.beginnerHelp=beginnerHelp;this.primary=primary;
        }
    }
    static final class Overview {
        final TextView status,network;
        Overview(TextView status,TextView network){this.status=status;this.network=network;}
    }
    private final Activity activity;
    private final CinemaUiFactory design;
    private final Actions actions;
    CinemaHomeView(Activity activity,CinemaUiFactory design,Actions actions){
        this.activity=activity;this.design=design;this.actions=actions;
    }
    private int dp(float v){return design.dp(v);}
    private TextView text(String content,int size,int color){return design.text(content,size,color);}
    private Button button(String title){return design.button(title);}
    private android.graphics.drawable.GradientDrawable rounded(int fill,int border,int radius){return design.rounded(fill,border,radius);}
    private android.graphics.drawable.GradientDrawable gradient(int[] colors,int radius,int border){return design.gradient(colors,radius,border);}
    private TextView kicker(String label){return design.kicker(label);}
    private TextView headline(String label,int size){return design.headline(label,size);}
    private void gap(LinearLayout parent,int amount){design.gap(parent,amount);}
    private LinearLayout panel(LinearLayout parent){return design.panel(parent);}
    private void addButton(LinearLayout card,Button b,boolean accent){design.addButton(card,b,accent);}
    private void styleRoomAction(Button b,boolean primary,int height){design.styleRoomAction(b,primary,height);}
    private LinearLayout actionTile(int vector,String title,String description,int accent,Runnable action){return design.actionTile(vector,title,description,accent,action);}
    private void sectionLead(LinearLayout parent,int art,String overline,String title,String subtitle,int accent){design.sectionLead(parent,art,overline,title,subtitle,accent);}
    private void tilePair(LinearLayout parent,LinearLayout first,LinearLayout second){design.tilePair(parent,first,second);}
    Feature buildFeature(LinearLayout body){
        LinearLayout feature=new LinearLayout(activity);
        feature.setOrientation(LinearLayout.VERTICAL);
        feature.setPadding(0,0,0,dp(6));
        // Reference home tabs route to real existing actions; no fictional catalog.
        LinearLayout quickNav=new LinearLayout(activity);
        quickNav.setGravity(Gravity.CENTER_VERTICAL);
        String[] homeLabels={"Inicio","Explorar","Salas","Mi lista"};
        int[] homeIcons={R.drawable.cz_art_home,R.drawable.cz_art_folder,R.drawable.cz_art_room,R.drawable.cz_art_queue};
        Runnable[] homeRoutes={()->actions.showTab(0),()->actions.showOneTapSources(),()->actions.showSession(0),()->{
            if(actions.isActiveRoom())actions.openSalaViva();else actions.showSession(0);
        }};
        for(int i=0;i<homeLabels.length;i++){
            final Runnable route=homeRoutes[i];
            TextView navItem=text(homeLabels[i],11,i==0?CZ_TEXT:CZ_MUTED);
            navItem.setGravity(Gravity.CENTER);navItem.setMinHeight(dp(52));navItem.setFocusable(true);
            android.graphics.drawable.Drawable art=activity.getDrawable(homeIcons[i]).mutate();
            art.setTint(i==0?CZ_TEXT:CZ_MUTED);art.setBounds(0,0,dp(20),dp(20));
            navItem.setCompoundDrawables(null,art,null,null);navItem.setCompoundDrawablePadding(dp(4));
            navItem.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x44C896FF),
                i==0?gradient(new int[]{0xff65338E,0xff27183F},13,0xff9564C5):rounded(0xff171321,0xff31273C,13),null));
            CinemaMotion.pressFeedback(navItem);
            navItem.setOnClickListener(v->route.run());
            LinearLayout.LayoutParams navLayout=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)navLayout.leftMargin=dp(5);quickNav.addView(navItem,navLayout);
        }
        feature.addView(quickNav,new LinearLayout.LayoutParams(-1,-2));gap(feature,10);
        ImageView scenery=new ImageView(activity);
        scenery.setImageResource(R.drawable.cz_pro_home);
        scenery.setScaleType(ImageView.ScaleType.CENTER_CROP);
        scenery.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int heroHeight=Math.min(240,Math.max(130,(activity.getResources().getConfiguration().screenWidthDp-32)/2));
        FrameLayout hero=new FrameLayout(activity);
        hero.setClipToOutline(true);hero.setBackground(rounded(CZ_BG,0,14));
        hero.addView(scenery,new FrameLayout.LayoutParams(-1,-1));
        View fade=new View(activity);
        fade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x000C0918,0x160C0918,0xdd0C0918,0xff0C0918}));
        hero.addView(fade,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout heroCopy=new LinearLayout(activity);
        heroCopy.setOrientation(LinearLayout.VERTICAL);heroCopy.setPadding(dp(4),0,dp(4),dp(6));
        FrameLayout.LayoutParams heroCopyParams=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        hero.addView(heroCopy,heroCopyParams);
        int copyHeight=Math.max(heroHeight+20,Math.min(245,(activity.getResources().getConfiguration().screenWidthDp-32)*5/9));
        feature.addView(hero,new LinearLayout.LayoutParams(-1,dp(copyHeight)));
        TextView heroTitle=headline("Bienvenido a\nCinema Pro",30);
        android.text.SpannableString heroWordmark=new android.text.SpannableString("Bienvenido a\nCinema Pro");
        heroWordmark.setSpan(new android.text.style.ForegroundColorSpan(0xffD38BFF),13,23,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        heroTitle.setText(heroWordmark);
        heroTitle.setLetterSpacing(-.03f);
        if(Build.VERSION.SDK_INT>=28)heroTitle.setAccessibilityHeading(true);
        heroCopy.addView(heroTitle);
        TextView heroSubtitle=text("Reproduce, comparte y disfruta\ndel mejor contenido, juntos.",14,CZ_TEXT);
        heroSubtitle.setLineSpacing(dp(2),1.06f);
        heroCopy.addView(heroSubtitle);
        // Actual playback continues from the owner engine, not demo progress bars.
        LinearLayout homeContinueCard=new LinearLayout(activity);homeContinueCard.setOrientation(LinearLayout.VERTICAL);
        homeContinueCard.setPadding(dp(12),dp(10),dp(12),dp(12));
        homeContinueCard.setBackground(gradient(new int[]{0xff271A3C,0xff16111F},16,0xff573B74));
        homeContinueCard.setVisibility(View.GONE);
        homeContinueCard.addView(headline("Continuar viendo",16));
        TextView homeContinueTitle=headline("Mi sala",15);homeContinueCard.addView(homeContinueTitle);
        TextView homeContinueState=text("Sala privada",12,CZ_MUTED);homeContinueCard.addView(homeContinueState);
        Button resumeRoom=button("▶  Continuar reproducción");
        addButton(homeContinueCard,resumeRoom,true);styleRoomAction(resumeRoom,true,48);
        resumeRoom.setOnClickListener(v->actions.openEcosystem());
        gap(feature,10);feature.addView(homeContinueCard,new LinearLayout.LayoutParams(-1,-2));
        gap(feature,4);
        Button watchTogether=button("▶  Ver juntos");
        Button homePrimaryButton=watchTogether;
        watchTogether.setContentDescription("Ver juntos. Elegir vídeo y crear sala automáticamente.");
        addButton(feature,watchTogether,true);
        watchTogether.setMinHeight(dp(54));
        watchTogether.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),
            gradient(new int[]{0xffC16BFF,0xff8D26DF,0xff6823C4},16,0xffBD75FF),null));
        watchTogether.setOnClickListener(v->actions.startOneTap());
        gap(feature,10);
        LinearLayout homeSocial=panel(feature);homeSocial.setPadding(dp(13),dp(10),dp(13),dp(12));
        homeSocial.setBackground(gradient(new int[]{0xff261937,0xff171221},17,0xff5B3D7E));
        sectionLead(homeSocial,R.drawable.cz_art_room,"SALA PRIVADA","Ver juntos",
            "Crea una sala o entra con una invitación.",CZ_ACCENT);
        LinearLayout homeSocialRow=new LinearLayout(activity);
        Button createFromHome=button("+  Crear sala"),joinFromHome=button("▦  Unirse a sala");
        styleRoomAction(createFromHome,true,48);styleRoomAction(joinFromHome,false,48);
        LinearLayout.LayoutParams createCell=new LinearLayout.LayoutParams(0,-2,1);
        createCell.rightMargin=dp(5);homeSocialRow.addView(createFromHome,createCell);
        LinearLayout.LayoutParams joinCell=new LinearLayout.LayoutParams(0,-2,1);
        joinCell.leftMargin=dp(5);homeSocialRow.addView(joinFromHome,joinCell);
        homeSocial.addView(homeSocialRow);
        createFromHome.setOnClickListener(v->actions.showSession(0));
        joinFromHome.setOnClickListener(v->actions.joinTv());
        TextView beginnerHelp=text("",13,CZ_MUTED);
        beginnerHelp.setVisibility(View.GONE);
        feature.addView(beginnerHelp);
        gap(feature,8);
        TextView sourceHeading=headline("Reproducción rápida",16);
        if(Build.VERSION.SDK_INT>=28)sourceHeading.setAccessibilityHeading(true);
        feature.addView(sourceHeading);
        gap(feature,6);
        LinearLayout sources=new LinearLayout(activity);
        addQuickSource(sources,R.drawable.cz_art_folder,"Vídeo local",0);
        addQuickSource(sources,R.drawable.cz_art_link,"Enlace",1);
        addQuickSource(sources,R.drawable.cz_art_demo,"Demostración",2);
        feature.addView(sources,new LinearLayout.LayoutParams(-1,-2));
        gap(feature,6);
        Button shareMyScreen=button("▣   LIVE Share\n      Comparte tu pantalla en vivo");
        addButton(feature,shareMyScreen,false);
        shareMyScreen.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        shareMyScreen.setContentDescription("LIVE Share. Compartir pantalla. Crea la sala y solicita permiso de Android.");
        shareMyScreen.setOnClickListener(v->actions.startGuidedScreenShare());
        LinearLayout.LayoutParams featuredParams=new LinearLayout.LayoutParams(-1,-2);
        featuredParams.bottomMargin=dp(12);
        body.addView(feature,featuredParams);

        return new Feature(feature,homeContinueCard,homeContinueTitle,homeContinueState,beginnerHelp,homePrimaryButton);
    }

    Overview buildOverview(LinearLayout body,LinearLayout feature){
        // LUMEN HOME: one prominent current state, one primary CTA, four illustrated journeys.
        LinearLayout overview=panel(body);
        overview.setPadding(dp(13),dp(9),dp(13),dp(10));
        TextView dashboardEyebrow=headline("Estados de tu sala",16);
        dashboardEyebrow.setTextColor(CZ_MUTED);
        overview.addView(dashboardEyebrow);
        TextView homeStatus=text("Sin sala activa",13,CZ_TEXT);
        homeStatus.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        homeStatus.setPadding(dp(3),dp(4),dp(3),dp(4));
        overview.addView(homeStatus);
        gap(overview,8);
        TextView homeNetworkInfo=text("Comprobando conexión local…",12,CZ_MUTED);
        overview.addView(homeNetworkInfo);
        gap(body,8);
        Button extraActions=button("⌄  Más funciones");
        addButton(body,extraActions,false);
        LinearLayout extraPanel=new LinearLayout(activity);
        extraPanel.setOrientation(LinearLayout.VERTICAL);
        extraPanel.setVisibility(View.GONE);
        body.addView(extraPanel);
        TextView explore=kicker("HERRAMIENTAS OPCIONALES");
        explore.setTextColor(CZ_ACCENT);
        extraPanel.addView(explore);
        gap(extraPanel,5);
        tilePair(extraPanel,
            actionTile(R.drawable.cz_art_room,"Ver juntos",
                "Crea una sesión para tu gente.",CZ_ACCENT,()->actions.showSession(0)),
            actionTile(R.drawable.cz_art_chat,"Sala Viva",
                "Chat y reacciones · se abre en navegador.",CZ_LILAC,()->actions.openSalaViva()));
        tilePair(extraPanel,
            actionTile(R.drawable.cz_art_live,"LIVE Share",
                "Enseña tu pantalla en directo.",CZ_CORAL,()->actions.showTab(2)),
            actionTile(R.drawable.cz_art_tv,"Ecosistema",
                "Móvil mando · TV cine · tablet apoyo.",CZ_MINT,()->actions.openEcosystem()));
        extraActions.setOnClickListener(v->{
            boolean show=extraPanel.getVisibility()!=View.VISIBLE;
            extraPanel.setVisibility(show?View.VISIBLE:View.GONE);
            extraActions.setText(show?"⌃  Ocultar funciones":"⌄  Más funciones");
        });
        Button tipsToggle=button("ⓘ  ¿Cómo empiezo?");
        addButton(body,tipsToggle,false);
        LinearLayout guide=panel(body);
        guide.setVisibility(View.GONE);
        sectionLead(guide,R.drawable.cz_art_queue,"GUÍA RÁPIDA",
            "De la idea a la sala","Tres pasos, sin configuraciones complicadas.",CZ_GOLD);
        guide.addView(text("PARA VER UNA PELÍCULA\n1. Toca Ver juntos y elige tu vídeo.\n2. Envía el enlace con el botón Compartir invitación.\n3. Pulsa Abrir mando y después Reproducir.\n\nPARA ENSEÑAR TU PANTALLA\n1. Toca Compartir mi pantalla.\n2. Acepta el permiso de Android y abre la aplicación que quieras mostrar.\n3. Invita a otra persona: la pantalla aparecerá en Directo y podrá activar su sonido.",13,CZ_MUTED));
        guide.addView(text("Los otros dispositivos deben estar en tu misma Wi-Fi o punto de acceso. Algunas aplicaciones protegidas no permiten capturar imagen o sonido.",12,CZ_MUTED));
        tipsToggle.setOnClickListener(v->{
            boolean expanded=guide.getVisibility()!=View.VISIBLE;
            guide.setVisibility(expanded?View.VISIBLE:View.GONE);
            tipsToggle.setText(expanded?"⌃  Ocultar guía":"ⓘ  ¿Cómo empiezo?");
        });
        // State stays at the very top; illustrations are below the operational action.
        body.removeView(overview);
        body.addView(overview,body.indexOfChild(feature)+1);

        return new Overview(homeStatus,homeNetworkInfo);
    }

    private void addQuickSource(LinearLayout parent,int icon,String name,int mode){
        LinearLayout row=new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(3),dp(9),dp(3),dp(8));
        row.setMinimumHeight(dp(84));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44C896FF),
            gradient(new int[]{0xff222031,0xff15151F},13,0xff40314F),null));
        ImageView image=new ImageView(activity);image.setImageResource(icon);
        image.setImageTintList(android.content.res.ColorStateList.valueOf(CZ_ACCENT));
        row.addView(image,new LinearLayout.LayoutParams(dp(26),dp(26)));
        TextView caption=text(mode==2?name+"\n(offline)":name,11,CZ_TEXT);
        caption.setGravity(Gravity.CENTER);
        row.addView(caption,new LinearLayout.LayoutParams(-1,-2));
        row.setFocusable(true);
        row.setContentDescription(name+". Seleccionar contenido y crear sala.");
        row.setOnClickListener(v->actions.quickSource(mode));
        LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-1,1);
        if(mode>0)cell.leftMargin=dp(8);
        parent.addView(row,cell);
    }

}
