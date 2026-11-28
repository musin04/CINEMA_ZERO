package es.cinemazero;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import static es.cinemazero.CinemaUiFactory.*;

/** Source selection UI; imports, conversion and playback remain behind typed actions. */
final class CinemaSourceView {
    interface Actions {
        void chooseVideo();
        void cancelImportOrConversion();
        void openNativePreview();
        void convertLocalVideo(boolean startAfter);
        void loadDemo();
        void showSourcePicker(int mode);
        void updateSourceMode();
    }
    private final Activity activity;
    private final CinemaUiFactory design;
    private final Actions actions;
    private LinearLayout content;
    private LinearLayout[] sourcePickerPanels;
    private TextView[] sourcePickerTabs;
    private EditText urlInput;
    private TextView chosenText,sourceMode;
    private Button browseButton,cancelImportButton,convertButton,toolsToggle;
    CinemaSourceView(Activity activity,CinemaUiFactory design,Actions actions){
        this.activity=activity;this.design=design;this.actions=actions;
    }
    LinearLayout content(){return content;}
    Button toolsToggle(){return toolsToggle;}
    EditText urlInput(){return urlInput;}
    TextView chosenText(){return chosenText;}
    TextView sourceMode(){return sourceMode;}
    Button browseButton(){return browseButton;}
    Button cancelButton(){return cancelImportButton;}
    Button convertButton(){return convertButton;}
    boolean isBuilt(){return sourcePickerPanels!=null;}
    private int dp(float v){return design.dp(v);}
    private TextView text(String content,int size,int color){return design.text(content,size,color);}
    private Button button(String title){return design.button(title);}
    private TextView kicker(String label){return design.kicker(label);}
    private TextView headline(String label,int size){return design.headline(label,size);}
    private LinearLayout panel(LinearLayout parent){return design.panel(parent);}
    private void addButton(LinearLayout card,Button b,boolean accent){design.addButton(card,b,accent);}
    private android.graphics.drawable.GradientDrawable rounded(int fill,int border,int radius){return design.rounded(fill,border,radius);}
    private android.graphics.drawable.GradientDrawable gradient(int[] colors,int radius,int border){return design.gradient(colors,radius,border);}
    void build(LinearLayout libraryPage){
        content=panel(libraryPage);
        content.setPadding(dp(14),dp(12),dp(14),dp(16));
        content.setBackground(gradient(new int[]{0xff1A142B,0xff12101F},20,0xff35264B));
        ImageView roomArt=new ImageView(activity);
        roomArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        roomArt.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        try(InputStream artwork=activity.getAssets().open("cinema-room-reference.jpg.base64")){
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            byte[] bytes=new byte[4096];int read;
            while((read=artwork.read(bytes))!=-1)buffer.write(bytes,0,read);
            byte[] jpeg=android.util.Base64.decode(buffer.toByteArray(),android.util.Base64.DEFAULT);
            Bitmap image=android.graphics.BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
            if(image==null)roomArt.setImageResource(R.drawable.cz_pro_mark);
            else roomArt.setImageBitmap(image);
        }catch(Exception unavailable){roomArt.setImageResource(R.drawable.cz_pro_mark);}
        content.addView(roomArt,new LinearLayout.LayoutParams(-1,dp(100)));
        TextView roomQuestion=headline("¿Qué vamos a ver?",23);
        roomQuestion.setGravity(Gravity.CENTER);
        roomQuestion.setPadding(0,dp(3),0,dp(12));
        content.addView(roomQuestion);
        chosenText=text("Sin contenido seleccionado",12,CZ_MUTED);
        chosenText.setPadding(dp(12),dp(11),dp(12),dp(11));
        chosenText.setBackground(rounded(0xff221E34,0xff403351,12));
        android.graphics.drawable.Drawable fileIndicator=activity.getDrawable(R.drawable.cz_art_movie).mutate();
        fileIndicator.setTint(CZ_MUTED);fileIndicator.setBounds(0,0,dp(20),dp(20));
        chosenText.setCompoundDrawablesRelative(fileIndicator,null,null,null);chosenText.setCompoundDrawablePadding(dp(9));
        content.addView(chosenText);
        browseButton=button("Importa un vídeo\nDesde tu dispositivo");
        addButton(content,browseButton,false);
        browseButton.setOnClickListener(v->actions.chooseVideo());
        cancelImportButton=button("■  Cancelar importación");
        addButton(content,cancelImportButton,false);
        cancelImportButton.setEnabled(false);cancelImportButton.setVisibility(View.GONE);
        cancelImportButton.setOnClickListener(v->actions.cancelImportOrConversion());
        Button preview=button("▶  VISTA PREVIA PRO · Media3");
        addButton(content,preview,true);
        preview.setOnClickListener(v->actions.openNativePreview());
        convertButton=button("⇄  Crear MP4 compatible (H.264 + AAC)");
        addButton(content,convertButton,false);
        convertButton.setOnClickListener(v->actions.convertLocalVideo(false));
        TextView compatibilityInfo=text("Para MKV/TS, Media3 puede adaptar el vídeo si tu dispositivo lo permite. La copia original se conserva.",12,CZ_MUTED);
        content.addView(compatibilityInfo);
        Button demo=button("▶  Probar vídeo de demostración");
        addButton(content,demo,false);
        demo.setOnClickListener(v->actions.loadDemo());
        TextView onlineLabel=kicker("ENLACE ONLINE");
        content.addView(onlineLabel);
        urlInput=new EditText(activity);
        urlInput.setId(View.generateViewId());onlineLabel.setLabelFor(urlInput.getId());
        urlInput.setTextSize(14);
        urlInput.setTextColor(CZ_TEXT);
        urlInput.setHintTextColor(CZ_MUTED);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(false);
        urlInput.setMinLines(2);urlInput.setMaxLines(4);
        urlInput.setPadding(dp(15),dp(14),dp(15),dp(14));
        urlInput.setBackground(rounded(CZ_INPUT,CZ_BORDER,13));
        urlInput.setHint("https://youtube.com/watch?v=...\nhttps://ejemplo.com/master.m3u8");
        urlInput.setText(activity.getSharedPreferences("form",android.content.Context.MODE_PRIVATE).getString("url",""));
        LinearLayout.LayoutParams input=new LinearLayout.LayoutParams(-1,-2);
        input.topMargin=dp(9);
        content.addView(urlInput,input);
        sourceMode=kicker("○  ESPERANDO TU VÍDEO");
        sourceMode.setTextSize(11);
        sourceMode.setLetterSpacing(.05f);
        sourceMode.setPadding(dp(11),dp(12),dp(11),dp(12));
        sourceMode.setBackground(rounded(CZ_SURFACE,CZ_BORDER,11));
        LinearLayout.LayoutParams detection=new LinearLayout.LayoutParams(-1,-2);
        detection.topMargin=dp(11);
        content.addView(sourceMode,detection);
        urlInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { actions.updateSourceMode(); }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        Button ytExample=button("▶  Cargar ejemplo oficial de YouTube");
        addButton(content,ytExample,false);
        ytExample.setOnClickListener(v -> {
            urlInput.setText("https://www.youtube.com/watch?v=M7lc1UVf-VE");
            actions.showSourcePicker(1);
            chosenText.setText("✓ Ejemplo oficial preparado.");
            actions.updateSourceMode();
        });
        // Secondary media tools live behind a disclosure, not in the main flow.
        toolsToggle=button("⚙  Más herramientas de contenido");
        addButton(content,toolsToggle,false);
        LinearLayout toolsDrawer=new LinearLayout(activity);
        toolsDrawer.setOrientation(LinearLayout.VERTICAL);
        toolsDrawer.setVisibility(View.GONE);
        toolsDrawer.setPadding(dp(9),dp(5),dp(9),dp(10));
        toolsDrawer.setBackground(rounded(CZ_RAISED,CZ_BORDER,13));
        for(Button action:new Button[]{preview,convertButton,demo,ytExample}){
            ((android.view.ViewGroup)action.getParent()).removeView(action);
            addButton(toolsDrawer,action,false);
        }
        content.addView(toolsDrawer);
        toolsToggle.setOnClickListener(v->{
            boolean open=toolsDrawer.getVisibility()!=View.VISIBLE;
            toolsDrawer.setVisibility(open?View.VISIBLE:View.GONE);
            toolsToggle.setText(open?"Ocultar herramientas  ⌃":"Más herramientas  ⌄");
        });
        TextView sourceNote=text("YouTube utiliza su reproductor oficial. Los archivos originales nunca se modifican.",12,CZ_MUTED);
        toolsDrawer.addView(sourceNote);
        // One choice at a time: long link forms no longer sit under local import controls.
        LinearLayout sourceSwitch=new LinearLayout(activity);
        sourceSwitch.setOrientation(LinearLayout.HORIZONTAL);
        sourceSwitch.setPadding(dp(4),dp(4),dp(4),dp(4));
        sourceSwitch.setBackground(rounded(CZ_HEADER,CZ_BORDER_SOFT,13));
        sourcePickerPanels=new LinearLayout[2];
        sourcePickerTabs=new TextView[2];
        String[] sourceLabels={"Archivo","Enlace"};
        for(int i=0;i<2;i++){
            final int choice=i;
            TextView tab=text(sourceLabels[i],14,CZ_TEXT);
            android.graphics.drawable.Drawable sourceIcon=activity.getDrawable(i==0?R.drawable.cz_art_folder:R.drawable.cz_art_link).mutate();
            sourceIcon.setBounds(0,0,dp(19),dp(19));sourceIcon.setTint(CZ_TEXT);
            tab.setCompoundDrawablesRelative(sourceIcon,null,null,null);tab.setCompoundDrawablePadding(dp(6));
            tab.setPadding(dp(12),0,dp(10),0);
            tab.setGravity(Gravity.CENTER);
            tab.setMinHeight(dp(48));tab.setClickable(true);tab.setFocusable(true);
            tab.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(49),1);
            p.setMargins(dp(2),0,dp(2),0);
            sourceSwitch.addView(tab,p);
            sourcePickerTabs[i]=tab;
            tab.setOnClickListener(v->actions.showSourcePicker(choice));
            sourcePickerPanels[i]=new LinearLayout(activity);
            sourcePickerPanels[i].setOrientation(LinearLayout.VERTICAL);
        }
        content.addView(sourceSwitch,2);
        content.addView(sourcePickerPanels[0],3);
        content.addView(sourcePickerPanels[1],4);
        moveControl(sourcePickerPanels[0],browseButton);
        moveControl(sourcePickerPanels[0],chosenText);
        // Cancellation stays reachable even if the user switches source tabs mid-import.
        content.removeView(cancelImportButton);
        content.addView(cancelImportButton,5,new LinearLayout.LayoutParams(-1,-2));
        moveControl(toolsDrawer,compatibilityInfo);
        for(View view:new View[]{onlineLabel,urlInput,sourceMode})
            moveControl(sourcePickerPanels[1],view);
        // The original import Button and its click listener remain the only import entry.
        android.graphics.drawable.GradientDrawable uploadSurface=rounded(0xff171326,0,14);
        uploadSurface.setStroke(dp(1),0xff9369BD,dp(5),dp(4));
        android.graphics.drawable.StateListDrawable uploadStates=new android.graphics.drawable.StateListDrawable();
        uploadStates.addState(new int[]{-android.R.attr.state_enabled},rounded(0xff1E192E,0xff403351,14));
        uploadStates.addState(new int[]{},uploadSurface);
        browseButton.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44C896FF),uploadStates,rounded(Color.WHITE,0,14)));
        browseButton.setMinHeight(dp(112));browseButton.setMinimumHeight(dp(112));
        browseButton.setPadding(dp(10),dp(13),dp(10),dp(12));browseButton.setGravity(Gravity.CENTER);
        browseButton.setTextSize(16);browseButton.setLineSpacing(dp(3),1f);
        android.text.SpannableString uploadCopy=new android.text.SpannableString("Importa un vídeo\nDesde tu dispositivo");
        uploadCopy.setSpan(new android.text.style.RelativeSizeSpan(.80f),17,uploadCopy.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        uploadCopy.setSpan(new android.text.style.ForegroundColorSpan(CZ_MUTED),17,uploadCopy.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        browseButton.setText(uploadCopy);
        android.graphics.drawable.Drawable cloud=activity.getDrawable(R.drawable.cz_room_upload).mutate();
        cloud.setBounds(0,0,dp(38),dp(38));browseButton.setCompoundDrawables(null,cloud,null,null);
        browseButton.setCompoundDrawablePadding(dp(5));
        browseButton.setContentDescription("Importa un vídeo desde tu dispositivo");
        toolsToggle.setText("Más herramientas  ⌄");toolsToggle.setTextSize(12);
        toolsToggle.setMinHeight(dp(40));toolsToggle.setMinimumHeight(dp(40));


    }

    void select(int mode){
        if(sourcePickerPanels==null||mode<0||mode>1)return;
        for(int i=0;i<2;i++){
            boolean active=i==mode;
            sourcePickerPanels[i].setVisibility(active?View.VISIBLE:View.GONE);
            sourcePickerTabs[i].setSelected(active);
            sourcePickerTabs[i].setTextColor(active?CZ_PRIMARY_INK:CZ_TEXT);
            sourcePickerTabs[i].setBackground(active?gradient(new int[]{0xffD28AFD,0xffA94DF0},12,0xffC995FA):rounded(0xff211B30,0,12));
            android.graphics.drawable.Drawable icon=sourcePickerTabs[i].getCompoundDrawablesRelative()[0];
            if(icon!=null)icon.setTint(active?CZ_PRIMARY_INK:CZ_TEXT);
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
