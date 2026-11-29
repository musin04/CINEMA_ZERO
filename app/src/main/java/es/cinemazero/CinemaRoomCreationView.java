package es.cinemazero;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.view.*;
import android.widget.*;
import static es.cinemazero.CinemaUiFactory.*;

/** Builds the room form and credential-gated invitation controls, without owning room state. */
final class CinemaRoomCreationView {
    interface Actions {
        String currentRoomUrl();
        void openAdvanced();
        void startRoom();
        void openEcosystem();
        void withReachableRoom(Runnable verifiedAction);
    }
    private final Activity activity;
    private final CinemaUiFactory design;
    private final Handler ui;
    private final Actions actions;
    EditText roomNameInput;
    TextView statusText,linkText,joinCodeText,qrNotice;
    Button createRoomAction,closeRoomAction,copyButton,share,open,qrDisclosure;
    LinearLayout qrDrawer;
    ImageView qrView;
    CinemaQrController qrController;
    CinemaRoomCreationView(Activity activity,CinemaUiFactory design,Handler ui,Actions actions){
        this.activity=activity;this.design=design;this.ui=ui;this.actions=actions;
    }
    private int dp(float n){return design.dp(n);}
    private TextView text(String content,int size,int color){return design.text(content,size,color);}
    private TextView headline(String label,int size){return design.headline(label,size);}
    private TextView kicker(String label){return design.kicker(label);}
    private Button button(String label){return design.button(label);}
    private LinearLayout panel(LinearLayout parent){return design.panel(parent);}
    private void gap(LinearLayout parent,int n){design.gap(parent,n);}
    private void addButton(LinearLayout parent,Button b,boolean accent){design.addButton(parent,b,accent);}
    private void styleRoomAction(Button b,boolean primary,int height){design.styleRoomAction(b,primary,height);}
    private void styleButton(Button b,boolean accent){design.styleButton(b,accent);}
    private FrameLayout iconArt(int vector,int accent,int size){return design.iconArt(vector,accent,size);}
    private android.graphics.drawable.GradientDrawable rounded(int fill,int border,int radius){return design.rounded(fill,border,radius);}
    private android.graphics.drawable.GradientDrawable gradient(int[] colors,int radius,int border){return design.gradient(colors,radius,border);}
    void build(LinearLayout roomPage){
        LinearLayout live=panel(roomPage);
        live.setPadding(dp(18),dp(14),dp(18),dp(15));
        live.setBackground(gradient(new int[]{0xff1B1727,0xff12101D},20,0xff393044));
        LinearLayout createHeading=new LinearLayout(activity);
        createHeading.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout createArt=iconArt(R.drawable.cz_art_room,0xffD088FA,58);
        createArt.setBackground(gradient(new int[]{0xff49305E,0xff271A3D},16,0xff9E65C9));
        LinearLayout.LayoutParams createArtLayout=new LinearLayout.LayoutParams(dp(58),dp(58));
        createArtLayout.rightMargin=dp(14);createHeading.addView(createArt,createArtLayout);
        LinearLayout createLabels=new LinearLayout(activity);createLabels.setOrientation(LinearLayout.VERTICAL);
        TextView createEyebrow=kicker("PASO 2 · CREAR SALA");
        createEyebrow.setTextColor(0xffE4A2FF);createEyebrow.setPadding(0,0,0,dp(4));
        createLabels.addView(createEyebrow);
        TextView createTitle=headline("Ponle nombre\na tu sala",22);createTitle.setPadding(0,0,0,0);
        createLabels.addView(createTitle);
        createHeading.addView(createLabels,new LinearLayout.LayoutParams(0,-2,1));
        live.addView(createHeading);
        gap(live,10);
        TextView createDescription=text("Comparte tu vídeo en una sala privada.",14,CZ_MUTED);
        createDescription.setPadding(0,0,0,dp(12));live.addView(createDescription);
        TextView roomNameLabel=kicker("NOMBRE DE TU SALA");roomNameLabel.setPadding(0,0,0,dp(4));
        live.addView(roomNameLabel);
        roomNameInput=new EditText(activity);
        roomNameInput.setId(View.generateViewId());roomNameLabel.setLabelFor(roomNameInput.getId());
        roomNameInput.setSingleLine(true);
        roomNameInput.setTextSize(15);
        roomNameInput.setTextColor(CZ_TEXT);
        roomNameInput.setHintTextColor(CZ_MUTED);
        roomNameInput.setHint("Ejemplo: Cine de casa");
        roomNameInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        roomNameInput.setText(activity.getSharedPreferences("form",android.content.Context.MODE_PRIVATE).getString("roomName","Mi cine"));
        roomNameInput.setBackground(gradient(new int[]{0xff201835,0xff161129},12,0xff523971));
        roomNameInput.setPadding(dp(14),dp(13),dp(14),dp(13));
        LinearLayout.LayoutParams roomNameLayout=new LinearLayout.LayoutParams(-1,-2);
        roomNameLayout.topMargin=dp(5);
        roomNameLayout.bottomMargin=dp(12);
        live.addView(roomNameInput,roomNameLayout);
        TextView privacyTitle=kicker("PRIVACIDAD");live.addView(privacyTitle);
        LinearLayout privateCard=new LinearLayout(activity);privateCard.setGravity(Gravity.CENTER_VERTICAL);
        privateCard.setPadding(dp(12),dp(9),dp(12),dp(9));
        privateCard.setBackground(gradient(new int[]{0xff211836,0xff161129},12,0xff725095));
        privateCard.addView(iconArt(R.drawable.cz_art_privacy,CZ_ACCENT,42),new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout privateCopy=new LinearLayout(activity);privateCopy.setOrientation(LinearLayout.VERTICAL);privateCopy.setPadding(dp(10),0,0,0);
        privateCopy.addView(headline("Privada",15));privateCopy.addView(text("Solo con invitación y PIN",12,CZ_MUTED));
        privateCard.addView(privateCopy,new LinearLayout.LayoutParams(0,-2,1));live.addView(privateCard);
        gap(live,5);
        Button advancedRoom=button("Opciones avanzadas  ›");addButton(live,advancedRoom,false);styleRoomAction(advancedRoom,false,44);
        advancedRoom.setOnClickListener(v->{actions.openAdvanced();});
        Button start=button("▶  Crear sala");
        addButton(live,start,true);createRoomAction=start;styleRoomAction(start,true,50);
        start.setOnClickListener(v->actions.startRoom());
        Button stop=button("■  Cerrar sala definitivamente");
        addButton(live,stop,false);closeRoomAction=stop;styleRoomAction(stop,false,48);
        stop.setOnClickListener(v->new CinemaDialog.Builder(activity)
            .destructive().setTitle("¿Cerrar toda la sala?")
            .setMessage("Esto desconecta a todos los invitados y desactiva LIVE SHARE. Para dejar de compartir solamente tu pantalla usa Detener LIVE en Compartir.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Cerrar sala",(dialog,which)->
                activity.startService(new Intent(activity,ShareService.class)
                    .setAction(ShareService.ACTION_STOP)))
            .show());
        gap(live,12);
        statusText=text("●  Estado: Detenido",13,CZ_SUCCESS);
        statusText.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        statusText.setPadding(dp(14),dp(10),dp(14),dp(10));
        statusText.setBackground(rounded(0xff171321,0xff50435F,12));
        live.addView(statusText);
        gap(live,8);
        linkText=text("Cuando inicies la sala, aquí aparecerá tu enlace privado.",13,CZ_TEXT);
        linkText.setTextIsSelectable(true);
        linkText.setPadding(dp(14),dp(11),dp(14),dp(11));
        linkText.setBackground(rounded(CZ_INPUT,CZ_BORDER_SOFT,12));
        live.addView(linkText);
        joinCodeText=text("CÓDIGO PRIVADO: —",14,CZ_TEXT);
        joinCodeText.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        joinCodeText.setLetterSpacing(.09f);
        joinCodeText.setPadding(dp(14),dp(12),dp(14),dp(12));
        joinCodeText.setBackground(rounded(CZ_RAISED,CZ_BORDER,12));
        LinearLayout.LayoutParams codeParams=new LinearLayout.LayoutParams(-1,-2);
        codeParams.topMargin=dp(9);
        live.addView(joinCodeText,codeParams);
        qrNotice=text("El QR incluye el código privado. Los invitados no podrán controlar la sala sin autorización.",12,CZ_MUTED);
        live.addView(qrNotice);
        qrView=new ImageView(activity);
        qrController=new CinemaQrController(qrView,ui);
        qrView.setVisibility(View.GONE);
        qrView.setPadding(dp(14),dp(14),dp(14),dp(14));
        qrView.setBackground(rounded(Color.WHITE,CZ_QR_BORDER,16));
        LinearLayout.LayoutParams qrLayout=new LinearLayout.LayoutParams(dp(235),dp(235));
        qrLayout.gravity=Gravity.CENTER_HORIZONTAL;
        qrLayout.topMargin=dp(18);
        qrLayout.bottomMargin=dp(12);
        live.addView(qrView,qrLayout);
        copyButton=button("▢  Copiar enlace privado");
        addButton(live,copyButton,false);
        copyButton.setEnabled(false);
        copyButton.setOnClickListener(v->{
            if(actions.currentRoomUrl()!=null){
                ((android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("Sala CINEMA ZERO",actions.currentRoomUrl()));
                CinemaNotice.makeText(activity,"Enlace copiado",Toast.LENGTH_SHORT).show();
            }
        });
        share=button("↗  Compartir invitación");
        addButton(live,share,false);
        share.setOnClickListener(v->actions.withReachableRoom(()->{
            Intent send=new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT,"Únete a mi sala CINEMA ZERO desde la misma Wi-Fi:\n"+actions.currentRoomUrl());
            activity.startActivity(Intent.createChooser(send,"Compartir acceso privado"));
        }));
        open=button("⛶  ENTRAR COMO ANFITRIÓN");
        addButton(live,open,true);
        // Managing an Android-owned room is a native task: never bounce the
        // owner into Chrome, where a lost browser tab looks like a lost room.
        // Owner controls use authenticated local loopback and require only our
        // actual running service. A Wi-Fi invitation probe is for GUEST links,
        // not for the host's native management button.
        open.setOnClickListener(v->actions.openEcosystem());
        // Room actions must stay reachable above QR and long invitation links.
        android.view.ViewGroup.LayoutParams openLayout=open.getLayoutParams();
        live.removeView(open);
        live.addView(open,live.indexOfChild(stop)+1,openLayout);
        // The QR takes up 235dp; show it only when explicitly requested.
        qrDrawer=new LinearLayout(activity);
        qrDrawer.setOrientation(LinearLayout.VERTICAL);
        qrDrawer.setVisibility(View.GONE);
        android.view.ViewGroup.LayoutParams qrLayoutPreserved=qrView.getLayoutParams();
        live.removeView(qrView);
        qrDrawer.addView(qrView,qrLayoutPreserved);
        qrDisclosure=button("▧  Mostrar QR de invitación");
        styleButton(qrDisclosure,false);
        LinearLayout.LayoutParams qrButtonLayout=new LinearLayout.LayoutParams(-1,dp(53));
        qrButtonLayout.topMargin=dp(8);
        int qrIndex=live.indexOfChild(copyButton);
        live.addView(qrDisclosure,qrIndex,qrButtonLayout);
        live.addView(qrDrawer,qrIndex+1,new LinearLayout.LayoutParams(-1,-2));
        qrDisclosure.setOnClickListener(v->{
            if(actions.currentRoomUrl()==null){
                CinemaNotice.makeText(activity,"Inicia tu sala para mostrar el QR",Toast.LENGTH_SHORT).show();return;
            }
            boolean expanded=qrDrawer.getVisibility()!=View.VISIBLE;
            qrDrawer.setVisibility(expanded?View.VISIBLE:View.GONE);
            qrDisclosure.setText(expanded?"⌃  Ocultar QR":"▧  Mostrar QR de invitación");
        });
    }
}
