// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.BaseFragment;

public final class LoginHelp {
    private LoginHelp() {}
    private static boolean sample, broken, restart, writing;
    private static String tr(String ru,String en){return Port120.tr(ru,en);}

    // Run before creating any native connections. Never change identity mid-session.
    public static void initialize(Context app) {
        if(BuildVars.APP_ID!=4)return;
        sample=true;
        BuildVars.LOGS_ENABLED=false;
        try {
            String[] pair=TelegramAppConfig.read(app);
            if(pair==null && VentryRelease.PACKAGE.equals(app.getPackageName())){
                pair=TelegramAppConfig.bundled(app);
                if(pair!=null)sample=false;
            }
            if(pair!=null){
                BuildVars.APP_ID=Integer.parseInt(pair[0]);
                BuildVars.APP_HASH=pair[1];
            }
        } catch(Exception unavailable){broken=true;}
    }
    private static boolean editable(BaseFragment page) {
        return sample && page.getParentActivity()!=null && UserConfig.getActivatedAccountsCount()==0;
    }
    public static View button(BaseFragment page,Context context) {
        if(!editable(page))return null;
        Button button=new Button(context);
        button.setAllCaps(false);
        button.setText(BuildVars.APP_ID==4 ? tr("Настроить Telegram API","Set up Telegram API")
                : tr("Telegram API · свой ID","Telegram API · custom ID"));
        button.setOnClickListener(v->show(page));
        return button;
    }
    public static boolean blocked(BaseFragment page) {
        if(restart){restartNotice(page);return true;}
        if(broken || writing){
            if(page.getParentActivity()!=null)Toast.makeText(page.getParentActivity(),writing
                ? tr("Сохраняем настройки…","Saving settings…")
                : tr("Не удалось прочитать Telegram API. Проверьте настройки перед входом.","Cannot read Telegram API settings. Check them before signing in."),Toast.LENGTH_LONG).show();
            return true;
        }
        return false;
    }
    public static String apiError(String error){
        if("API_ID_PUBLISHED_FLOOD".equals(error))return tr(
            "Telegram ограничил этот API ID. Повторный запрос кода не поможет. Используйте данные своего приложения в настройках Telegram API.",
            "Telegram limited this API ID. Retrying the code will not help. Use your own app credentials in Telegram API settings.");
        return tr("Telegram отклонил API ID или API hash. Проверьте оба значения в настройках Telegram API.",
                "Telegram rejected the API ID or API hash. Check both in Telegram API settings.");
    }
    public static String delivery(boolean test){
        if(test)return tr("Тестовый сервер. Для обычного номера вернитесь назад и отключите тестовый сервер.",
                          "Test server. For a regular number, go back and disable the test server.");
        return tr("Откройте служебный чат «Telegram» на устройстве, где уже выполнен вход с этим номером. Проверьте архив.",
                  "Open the Telegram service chat in an existing session for this number. Check archived chats too.");
    }
    private static void restartNotice(BaseFragment page) {
        Activity host=page.getParentActivity();
        if(host==null || page.isPaused())return;
        page.showDialog(new AlertDialog.Builder(host).setTitle(tr("Перезапустите VentryGram","Restart VentryGram"))
            .setMessage(tr("В сведениях о приложении нажмите «Остановить», затем откройте VentryGram снова. Данные очищать не нужно.",
                        "Tap Force stop in App info, then open VentryGram again. Keep your app data."))
            .setPositiveButton(tr("О приложении","App info"),(d,w)->{
                try {host.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:"+host.getPackageName())));} catch(RuntimeException ignored){}
            }).setNegativeButton(android.R.string.cancel,null).create());
    }
    private static void show(BaseFragment page) {
        if(!editable(page)||page.isPaused()||blockedWhileSaving(page))return;
        Activity host=page.getParentActivity();
        LinearLayout form=new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad=AndroidUtilities.dp(20);
        form.setPadding(pad,0,pad,0);
        EditText id=new EditText(host),hash=new EditText(host);
        id.setHint("API ID");
        id.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        hash.setHint("API hash");
        hash.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        for(EditText f:new EditText[]{id,hash}){
            f.setSingleLine(true);f.setSaveEnabled(false);
            if(Build.VERSION.SDK_INT>=26)f.setImeOptions(f.getImeOptions() |
                    android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            if(Build.VERSION.SDK_INT>=26)f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            form.addView(f);
        }
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("Telegram API")
            .setMessage(tr("Для тестов доступен общий ID с ограничениями. Здесь можно ввести данные своего приложения с my.telegram.org/apps. Хранятся на устройстве. Не вводите пароль или код входа.",
                "The shared test ID has limits. Enter your own app details from my.telegram.org/apps. Stored on this device. Never enter a password or login code here."))
            .setView(form).setPositiveButton(android.R.string.ok,null)
            .setNegativeButton(android.R.string.cancel,null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!editable(page)||page.isPaused()||writing||restart)return;
            String value=id.getText().toString().trim(), secret=hash.getText().toString().trim();
            if(!TelegramAppConfig.valid(value,secret)){
                hash.setError(tr("Нужны свой числовой API ID и API hash из 32 шестнадцатеричных символов",
                        "Use your own numeric API ID and a 32-digit hexadecimal API hash"));return;
            }
            writing=true;
            hash.setText("");dialog.dismiss();
            Utilities.globalQueue.postRunnable(()->{
                try {
                    TelegramAppConfig.save(host.getApplicationContext(),value,secret);
                    AndroidUtilities.runOnUIThread(()->{
                        writing=false;restart=true;
                        if(page.getParentActivity()==host)restartNotice(page);
                    });
                }catch(Exception failure){
                    AndroidUtilities.runOnUIThread(()->{
                        writing=false;
                        Toast.makeText(host,tr("Не удалось сохранить Telegram API","Could not save Telegram API"),Toast.LENGTH_LONG).show();
                    });
                }
            });
        }));
        page.showDialog(dialog);
    }
    private static boolean blockedWhileSaving(BaseFragment page){
        return (writing||restart) && blocked(page);
    }
}
