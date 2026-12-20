package wangdaye.com.geometricweather.theme.resource.utils;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.AnyRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class ResourceUtils {

    @AnyRes
    public static int getResId(Context context, String resName, String type) {
        try {
            int id = context.getClassLoader()
                    .loadClass(context.getPackageName() + ".R$" + type)
                    .getField(resName)
                    .getInt(null);
            if (id != 0) {
                return id;
            }
        } catch (Exception ignored) {
        }
        try {
            return context.getResources().getIdentifier(resName, type, context.getPackageName());
        } catch (Exception e) {
            return 0;
        }
    }

    @NonNull
    public static Uri getDrawableUri(String pkgName, String resType, String resName) {
        return new Uri.Builder()
                .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                .authority(pkgName)
                .appendPath(resType)
                .appendPath(resName)
                .build();
    }

    public static <T> T nonNull(@Nullable T obj) throws NullException {
        if (obj == null) {
            throw new NullException();
        }
        return obj;
    }

    public static int nonNull(int resId) throws NullResourceIdException {
        if (resId == 0) {
            throw new NullResourceIdException();
        }
        return resId;
    }

    public static class NullException extends Exception {

        public NullException() {
            super("Null Object.");
        }
    }

    public static class NullResourceIdException extends Exception {

        public NullResourceIdException() {
            super("Null Resource.");
        }
    }
}
