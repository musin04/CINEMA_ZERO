package es.cinemazero;

import android.app.Activity;
import android.content.ClipData;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import static es.cinemazero.CinemaUiFactory.*;

/** Invitation card: binds existing room controls once, then renders a credential-gated snapshot. */
final class CinemaInvitationView {
    interface Actions {
        String currentRoomUrl();
        String ownerRoomUrl();
        boolean isActiveRoom();
        void openEcosystem();
        void showSessionStep(int step);
        void startGuidedScreenShare();
    }
    private final Activity activity;
    private final CinemaUiFactory design;
    private final Actions actions;
    private TextView linkText,joinCodeText,inviteHeadline,inviteSubtitle,inviteNextStep;
    private Button copyButton,inviteShareAction,invitePlaybackAction,inviteManageAction,inviteCodeCopy,inviteQrAction,inviteReturnAction,inviteLiveShortcut;
    private View inviteQrIcon,inviteQrNotice;
    private LinearLayout inviteQrDrawer,invitePinCard,inviteProgressRow;
    private TextView[] inviteProgressSteps;
    private InviteSeal inviteMark;
    private int inviteVisualState=-1;
    CinemaInvitationView(Activity activity,CinemaUiFactory design,Actions actions){
        this.activity=activity;this.design=design;this.actions=actions;
    }
    private int dp(float v){return design.dp(v);}
    private TextView text(String content,int size,int color){return design.text(content,size,color);}
    private Button button(String title){return design.button(title);}
    private TextView kicker(String label){return design.kicker(label);}
    private TextView headline(String label,int size){return design.headline(label,size);}
    private LinearLayout panel(LinearLayout parent){return design.panel(parent);}
    private FrameLayout iconArt(int vector,int accent,int size){return design.iconArt(vector,accent,size);}
    private void addButton(LinearLayout card,Button b,boolean accent){design.addButton(card,b,accent);}
    private void styleRoomAction(Button b,boolean primary,int height){design.styleRoomAction(b,primary,height);}
    private void styleInviteAction(Button b,boolean primary,int height,int icon){design.styleInviteAction(b,primary,height,icon);}
    private android.graphics.drawable.GradientDrawable rounded(int fill,int border,int radius){return design.rounded(fill,border,radius);}
    private android.graphics.drawable.GradientDrawable gradient(int[] colors,int radius,int border){return design.gradient(colors,radius,border);}
    private static void setTextIfChanged(TextView view,String value){
        if(!android.text.TextUtils.equals(view.getText(),value))view.setText(value);
    }
    void build(LinearLayout parent,TextView linkText,TextView joinCodeText,TextView qrNotice,
            Button qrDisclosure,LinearLayout qrDrawer,ImageView qrView,Button copyButton,Button share,Button open){
        this.linkText=linkText;this.joinCodeText=joinCodeText;this.copyButton=copyButton;
        // Reference invitation: compact success/status card and genuine room PIN.
        LinearLayout invite=panel(parent);
        invite.setPadding(dp(14),dp(12),dp(14),dp(14));
        invite.setBackground(gradient(new int[]{0xff20132F,0xff130D20,0xff100D18},25,0xff63408B));
        // Vector-drawn neon seal: concentric halo, luminous ring and rounded check,
        // matching the approved reference rather than using a system font glyph.
        InviteSeal successMark=new InviteSeal(activity);
        inviteMark=successMark;
        successMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams glowLayout=new LinearLayout.LayoutParams(dp(152),dp(125));
        glowLayout.gravity=Gravity.CENTER_HORIZONTAL;invite.addView(successMark,glowLayout);
        inviteHeadline=headline("¡Sala creada!",21);
        inviteHeadline.setGravity(Gravity.CENTER);inviteHeadline.setPadding(0,dp(1),0,dp(6));
        inviteHeadline.setIncludeFontPadding(false);
        invite.addView(inviteHeadline);
        inviteSubtitle=text("Tu sala se está activando. En unos segundos estará lista para invitar a otros.",13,CZ_MUTED);
        inviteSubtitle.setGravity(Gravity.CENTER);inviteSubtitle.setPadding(dp(4),0,dp(4),0);
        inviteSubtitle.setIncludeFontPadding(false);inviteSubtitle.setLineSpacing(dp(2),1f);
        invite.addView(inviteSubtitle);
        // Progress derives only from observable request/service/link states.
        LinearLayout inviteProgress=new LinearLayout(activity);inviteProgress.setGravity(Gravity.CENTER);inviteProgressRow=inviteProgress;
        inviteProgress.setVisibility(View.GONE);
        inviteProgressSteps=new TextView[4];String[] labels={"Solicitud","Sala","Enlace","Lista"};
        for(int i=0;i<labels.length;i++){
            TextView progress=text("○\n"+labels[i],10,CZ_MUTED);
            progress.setGravity(Gravity.CENTER);progress.setMinHeight(dp(42));
            inviteProgress.addView(progress,new LinearLayout.LayoutParams(0,-2,1));inviteProgressSteps[i]=progress;
            if(i<3){View connector=new View(activity);connector.setBackgroundColor(0xff603C82);
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(10),dp(2));cp.gravity=Gravity.CENTER_VERTICAL;inviteProgress.addView(connector,cp);}
        }
        LinearLayout.LayoutParams progressLayout=new LinearLayout.LayoutParams(-1,-2);progressLayout.topMargin=dp(8);
        invite.addView(inviteProgress,progressLayout);
        inviteNextStep=text("",12,CZ_MUTED);
        inviteNextStep.setGravity(Gravity.CENTER);inviteNextStep.setVisibility(View.GONE);
        invite.addView(inviteNextStep);
        for(View control:new View[]{linkText,joinCodeText,qrNotice,qrDisclosure,qrDrawer,
            copyButton,share,open})moveControl(invite,control);
        LinearLayout pinCard=new LinearLayout(activity);invitePinCard=pinCard;
        pinCard.setVisibility(View.GONE);
        pinCard.setGravity(Gravity.CENTER_VERTICAL);
        pinCard.setPadding(dp(12),dp(9),dp(10),dp(9));
        pinCard.setMinimumHeight(dp(68));
        pinCard.setBackground(gradient(new int[]{0xff332045,0xff20162D,0xff191321},18,0xffC26EFC));
        FrameLayout qrIcon=iconArt(R.drawable.cz_room_qr,0xffD593FF,48);
        inviteQrIcon=qrIcon;
        qrIcon.setBackground(gradient(new int[]{0xff523064,0xff2F1D46},16,0xff64427F));
        LinearLayout.LayoutParams qrIconLayout=new LinearLayout.LayoutParams(dp(48),dp(48));
        qrIconLayout.rightMargin=dp(10);pinCard.addView(qrIcon,qrIconLayout);
        qrIcon.setClickable(true);qrIcon.setFocusable(true);qrIcon.setContentDescription("Mostrar u ocultar QR de invitación");
        qrIcon.setOnClickListener(v->{if(actions.currentRoomUrl()!=null)qrDisclosure.performClick();});
        LinearLayout pinLabels=new LinearLayout(activity);pinLabels.setOrientation(LinearLayout.VERTICAL);
        TextView pinLabel=kicker("CÓDIGO DE SALA");pinLabel.setPadding(0,0,0,dp(3));pinLabels.addView(pinLabel);
        invite.removeView(joinCodeText);
        joinCodeText.setTextSize(25);joinCodeText.setTextColor(CZ_TEXT);
        joinCodeText.setGravity(Gravity.START);joinCodeText.setPadding(0,0,0,0);
        joinCodeText.setBackground(null);joinCodeText.setLetterSpacing(.09f);
        joinCodeText.setIncludeFontPadding(false);joinCodeText.setMaxLines(1);
        joinCodeText.setAutoSizeTextTypeUniformWithConfiguration(15,25,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        pinLabels.addView(joinCodeText,new LinearLayout.LayoutParams(-1,-2));
        pinCard.addView(pinLabels,new LinearLayout.LayoutParams(0,-2,1));
        inviteCodeCopy=button("");
        inviteCodeCopy.setContentDescription("Copiar código de sala");
        inviteCodeCopy.setPadding(0,0,0,0);inviteCodeCopy.setMinWidth(0);inviteCodeCopy.setMinimumWidth(0);
        inviteCodeCopy.setMinHeight(0);inviteCodeCopy.setMinimumHeight(0);
        inviteCodeCopy.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x55C896FF),
            rounded(0xff30233E,0xff463459,13),null));
        android.graphics.drawable.Drawable pinCopyArt=activity.getDrawable(R.drawable.cz_room_copy).mutate();
        pinCopyArt.setBounds(0,0,dp(22),dp(22));inviteCodeCopy.setCompoundDrawables(null,null,null,null);
        // The icon is a centered drawable; no platform text glyph or fake PIN.
        inviteCodeCopy.setForeground(new android.graphics.drawable.InsetDrawable(pinCopyArt,dp(13)));
        inviteCodeCopy.setOnClickListener(v->{
            String pin=SessionVault.preferences(activity).getString("pin","");
            if(!actions.isActiveRoom()||pin.isEmpty())return;
            ((android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("Código de sala",pin));
            CinemaNotice.makeText(activity,"Código copiado",Toast.LENGTH_SHORT).show();
        });
        pinCard.addView(inviteCodeCopy,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout.LayoutParams pinLayout=new LinearLayout.LayoutParams(-1,-2);pinLayout.topMargin=dp(12);pinLayout.bottomMargin=dp(4);
        invite.addView(pinCard,pinLayout);
        qrDrawer.setVisibility(View.GONE);
        inviteQrDrawer=qrDrawer;
        qrView.setBackground(rounded(Color.WHITE,0xffA763FF,19));
        qrView.setPadding(dp(14),dp(14),dp(14),dp(14));
        linkText.setVisibility(View.GONE);
        qrNotice.setVisibility(View.GONE);
        invite.removeView(qrDrawer);
        invite.addView(qrDrawer,new LinearLayout.LayoutParams(-1,-2));
        invite.removeView(share);
        addButton(invite,share,true);
        share.setText("↗  Compartir invitación");
        styleInviteAction(share,true,48,R.drawable.cz_invite_share);inviteShareAction=share;share.setVisibility(View.GONE);
        Button openOwnerPlayback=button("▶  Abrir mando de reproducción");
        addButton(invite,openOwnerPlayback,false);styleInviteAction(openOwnerPlayback,false,46,R.drawable.cz_invite_play);openOwnerPlayback.setVisibility(View.GONE);
        invitePlaybackAction=openOwnerPlayback;
        openOwnerPlayback.setContentDescription("Abrir el mando del anfitrión para reproducir o pausar la sala");
        openOwnerPlayback.setOnClickListener(v->{
            if(!actions.isActiveRoom()||actions.ownerRoomUrl()==null)return;
            actions.openEcosystem();
        });
        invite.removeView(open);
        addButton(invite,open,false);
        open.setText("⚙  Gestionar sala");styleInviteAction(open,false,46,R.drawable.cz_invite_manage);inviteManageAction=open;open.setVisibility(View.GONE);
        Button retryInvite=button("Crear sala");
        addButton(invite,retryInvite,true);styleRoomAction(retryInvite,true,48);
        retryInvite.setOnClickListener(v->actions.showSessionStep(1));
        retryInvite.setVisibility(View.GONE);
        inviteReturnAction=retryInvite;
        // Secondary functions remain reachable in a separate, compact disclosure.
        // The reference card itself contains exactly the PIN and the three main actions.
        LinearLayout extras=panel(parent);
        extras.setPadding(dp(12),dp(4),dp(12),dp(10));
        extras.setBackground(gradient(new int[]{0xff21182D,0xff15121E},18,0xff392A4B));
        LinearLayout details=new LinearLayout(activity);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setVisibility(View.GONE);
        Button more=button("Opciones adicionales  ⌄");
        addButton(extras,more,false);styleRoomAction(more,false,44);more.setTextSize(13);
        extras.addView(details);
        for(View control:new View[]{linkText,qrNotice,qrDisclosure,copyButton})
            moveControl(details,control);
        linkText.setVisibility(View.VISIBLE);
        qrNotice.setVisibility(View.VISIBLE);inviteQrNotice=qrNotice;
        qrNotice.setText("El QR y el enlace incluyen acceso privado a tu sala.");qrNotice.setTextSize(12);
        qrNotice.setPadding(0,dp(5),0,dp(5));
        qrDisclosure.setVisibility(View.VISIBLE);
        styleRoomAction(qrDisclosure,false,44);styleRoomAction(copyButton,false,44);
        for(View control:new View[]{linkText,qrNotice,qrDisclosure,copyButton}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(5);control.setLayoutParams(lp);
        }
        qrDisclosure.setText("▧  Mostrar QR");
        inviteQrAction=qrDisclosure;
        qrDisclosure.setOnClickListener(v->{
            if(actions.currentRoomUrl()==null)return;
            boolean expanded=qrDrawer.getVisibility()!=View.VISIBLE;
            qrDrawer.setVisibility(expanded?View.VISIBLE:View.GONE);
            qrDisclosure.setText(expanded?"⌃  Ocultar QR":"▧  Mostrar QR");
        });
        Button shareFromRoom=button("◎  Compartir pantalla ahora");
        addButton(details,shareFromRoom,false);styleRoomAction(shareFromRoom,false,44);inviteLiveShortcut=shareFromRoom;
        shareFromRoom.setOnClickListener(v->actions.startGuidedScreenShare());
        Button editRoom=button("←  Ajustar los detalles de la sala");
        addButton(details,editRoom,false);styleRoomAction(editRoom,false,44);
        editRoom.setOnClickListener(v->actions.showSessionStep(1));
        more.setOnClickListener(v->{
            boolean expanded=details.getVisibility()!=View.VISIBLE;
            details.setVisibility(expanded?View.VISIBLE:View.GONE);
            more.setText(expanded?"Opciones adicionales  ⌃":"Opciones adicionales  ⌄");
            more.setContentDescription(expanded?"Ocultar opciones adicionales":"Mostrar opciones adicionales");
        });
    }
    void render(String status,boolean roomActive,boolean preparing,boolean live,String pin,String currentRoomUrl,String ownerRoomUrl){
        if(joinCodeText==null||linkText==null||copyButton==null)return;
        setTextIfChanged(joinCodeText,!roomActive||pin.isEmpty()?"—":pin);
        int visual=roomActive?2:preparing?1:status.startsWith("ERROR")?3:0;
        if(inviteMark!=null&&inviteVisualState!=visual){
            inviteVisualState=visual;
            inviteMark.setState(visual);
            android.view.ViewGroup.LayoutParams sealSize=inviteMark.getLayoutParams();
            sealSize.width=dp(visual==0||visual==3?112:152);sealSize.height=dp(visual==0||visual==3?92:125);
            inviteMark.setLayoutParams(sealSize);
        }
        if(inviteHeadline!=null)setTextIfChanged(inviteHeadline,roomActive?"¡Sala creada!":
            preparing?"Preparando tu sala":status.startsWith("ERROR")?"No se pudo crear la sala":"Crea tu sala privada");
        if(inviteReturnAction!=null){inviteReturnAction.setVisibility(visual==0||visual==3?View.VISIBLE:View.GONE);
            setTextIfChanged(inviteReturnAction,visual==3?"Volver a intentar":"Crear sala");}
        setTextIfChanged(linkText,currentRoomUrl == null ?
            (roomActive?"Enlace pendiente. Comprueba la conexión Wi-Fi.":preparing?"Preparando enlace…":"El enlace estará disponible al crear la sala.") :
            "Dirección privada:\n" + currentRoomUrl);
        copyButton.setEnabled(currentRoomUrl != null);
        boolean inviteLinkReady=roomActive&&currentRoomUrl!=null;
        boolean inviteOwnerReady=roomActive&&ownerRoomUrl!=null;
        // Resolve a single final presentation per refresh. Avoid toggling text
        // and visibility twice every second while the network is recovering.
        String inviteDescription=roomActive?
            (!inviteLinkReady?"Sala creada. Activa Wi-Fi o el punto de acceso para invitar.":
                live?"Tu pantalla se está compartiendo. Invita a tus amigos.":"Comparte la invitación y empieza a ver juntos."):
            preparing?"Tu sala se está activando. En unos segundos estará lista para invitar a otros.":
            status.startsWith("ERROR")?"Revisa la conexión y vuelve a crear tu sala.":"El código y la invitación aparecerán cuando esté lista.";
        if(inviteSubtitle!=null)setTextIfChanged(inviteSubtitle,inviteDescription);
        String readinessMessage=visual==3?status:
            roomActive&&!inviteLinkReady?"Esperando una dirección de red local.":
            inviteLinkReady&&!inviteOwnerReady?"El enlace de invitación está listo. El mando aún no está disponible.":"";
        if(inviteNextStep!=null){
            setTextIfChanged(inviteNextStep,readinessMessage);
            inviteNextStep.setVisibility(readinessMessage.isEmpty()?View.GONE:View.VISIBLE);
        }
        if(inviteProgressRow!=null)inviteProgressRow.setVisibility(preparing||roomActive&&!inviteLinkReady?View.VISIBLE:View.GONE);
        if(invitePinCard!=null)invitePinCard.setVisibility(roomActive&&!pin.isEmpty()?View.VISIBLE:View.GONE);
        if(inviteShareAction!=null)inviteShareAction.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        if(invitePlaybackAction!=null)invitePlaybackAction.setVisibility(inviteOwnerReady?View.VISIBLE:View.GONE);
        if(inviteManageAction!=null)inviteManageAction.setVisibility(inviteOwnerReady?View.VISIBLE:View.GONE);
        if(inviteQrNotice!=null)inviteQrNotice.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        if(inviteQrAction!=null)inviteQrAction.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        copyButton.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        if(inviteLiveShortcut!=null)inviteLiveShortcut.setEnabled(!preparing);
        if(inviteProgressSteps!=null){
            boolean[] complete={roomActive||preparing,roomActive,currentRoomUrl!=null,currentRoomUrl!=null&&ownerRoomUrl!=null};
            String[] labels={"Solicitud","Sala","Enlace","Lista"};
            for(int i=0;i<complete.length;i++){
                boolean pending=preparing&&i==1;
                setTextIfChanged(inviteProgressSteps[i],(complete[i]?"✓":pending?"◉":"○")+"\n"+labels[i]);
                inviteProgressSteps[i].setTextColor(complete[i]?CZ_ACCENT:pending?CZ_LILAC:CZ_MUTED);
            }
        }
        if(inviteShareAction!=null)inviteShareAction.setEnabled(currentRoomUrl!=null);
        if(invitePlaybackAction!=null)invitePlaybackAction.setEnabled(roomActive&&ownerRoomUrl!=null);
        if(inviteManageAction!=null)inviteManageAction.setEnabled(roomActive&&ownerRoomUrl!=null);
        if(inviteCodeCopy!=null)inviteCodeCopy.setEnabled(roomActive&&!pin.isEmpty());
        if(inviteQrAction!=null)inviteQrAction.setEnabled(currentRoomUrl!=null);
        if(inviteQrIcon!=null){inviteQrIcon.setEnabled(currentRoomUrl!=null);inviteQrIcon.setAlpha(currentRoomUrl==null?.55f:1f);}
        if(inviteQrDrawer!=null&&currentRoomUrl==null){
            inviteQrDrawer.setVisibility(View.GONE);
            if(inviteQrAction!=null)setTextIfChanged(inviteQrAction,"▧  Mostrar QR");
        }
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
