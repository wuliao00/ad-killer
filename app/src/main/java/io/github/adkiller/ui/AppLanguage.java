package io.github.adkiller.ui;

import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import io.github.adkiller.core.UiLanguage;

/** UI language only. No Config/Store access, engine call, permission request, or network operation. */
public final class AppLanguage {
    private AppLanguage(){}
    public static UiLanguage choice(Context context){
        if(Build.VERSION.SDK_INT>=33){
            LocaleList current=context.getSystemService(LocaleManager.class).getApplicationLocales();
            return UiLanguage.fromStored(current.isEmpty()?"":current.get(0).toLanguageTag());
        }
        Object stored=context.getSharedPreferences("ui_language",Context.MODE_PRIVATE).getAll().get("choice");
        return UiLanguage.fromStored(stored instanceof String?(String)stored:"");
    }
    public static Context wrap(Context base){
        if(Build.VERSION.SDK_INT>=33)return base; // Framework applies and persists app locales, including system Settings changes.
        UiLanguage value=choice(base);if(value==UiLanguage.SYSTEM)return base;
        Configuration configuration=new Configuration(base.getResources().getConfiguration());
        LocaleList locales=LocaleList.forLanguageTags(value.tag);configuration.setLocales(locales);configuration.setLayoutDirection(locales.get(0));
        return base.createConfigurationContext(configuration);
    }
    public static boolean select(Context context,UiLanguage selected){
        if(selected==null)throw new IllegalArgumentException("Missing UI language");
        if(choice(context)==selected)return false;
        if(Build.VERSION.SDK_INT>=33){
            context.getSystemService(LocaleManager.class).setApplicationLocales(LocaleList.forLanguageTags(selected.tag));
        }else if(!context.getSharedPreferences("ui_language",Context.MODE_PRIVATE).edit().putString("choice",selected.tag).commit()){
            throw new IllegalStateException("Could not persist UI language");
        }
        return true;
    }
}
