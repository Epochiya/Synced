package com.epochiya.synced.server;

import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.IBinder;
import android.util.DisplayMetrics;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lists the TV's launchable apps with their real names and banners/icons, read straight from each APK. */
final class Apps {
    private static final int BANNER_W = 240, BANNER_H = 135, ICON = 96;

    private Apps() {
    }

    static void write(DataOutputStream out) throws IOException {
        Set<String> components = new LinkedHashSet<>();
        Set<String> packages = new LinkedHashSet<>();
        collect("android.intent.category.LEANBACK_LAUNCHER", components, packages, false);
        collect("android.intent.category.LAUNCHER", components, packages, true);

        Object pm = packageManager();
        List<String> list = new ArrayList<>(components);
        out.writeByte(Server.APPS);
        out.writeShort(list.size());
        for (String c : list) {
            String label = c.substring(0, c.indexOf('/'));
            boolean banner = false;
            byte[] png = new byte[0];
            try {
                ActivityInfo ai = (ActivityInfo) call(pm, "getActivityInfo", ComponentName.unflattenFromString(c), 0, 0);
                ApplicationInfo app = ai.applicationInfo;
                Resources res = resources(app);
                CharSequence l = text(res, ai.nonLocalizedLabel, ai.labelRes);
                if (l == null) l = text(res, app.nonLocalizedLabel, app.labelRes);
                if (l != null) label = l.toString();
                int bannerRes = ai.banner != 0 ? ai.banner : app.banner;
                int iconRes = ai.icon != 0 ? ai.icon : app.icon;
                if (bannerRes != 0) {
                    png = render(res.getDrawable(bannerRes, null), BANNER_W, BANNER_H);
                    banner = png.length > 0;
                }
                if (!banner && iconRes != 0) png = render(res.getDrawable(iconRes, null), ICON, ICON);
            } catch (Exception ignored) {
                // Fall back to the package name with no image.
            }
            out.writeUTF(c);
            out.writeUTF(label);
            out.writeBoolean(banner);
            out.writeInt(png.length);
            out.write(png);
        }
    }

    /** Phone-style apps are only added when the package has no TV entry. */
    private static void collect(String category, Set<String> components, Set<String> packages, boolean skipKnown) {
        String listing = Shell.run("cmd", "package", "query-activities", "--brief", "-a", "android.intent.action.MAIN", "-c", category);
        for (String line : listing.split("\n")) {
            line = line.trim();
            int slash = line.indexOf('/');
            if (slash <= 0 || line.contains(" ")) continue;
            String pkg = line.substring(0, slash);
            if (skipKnown && packages.contains(pkg)) continue;
            packages.add(pkg);
            components.add(line);
        }
    }

    private static CharSequence text(Resources res, CharSequence direct, int id) {
        if (direct != null) return direct;
        if (id == 0) return null;
        try {
            return res.getText(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Object packageManager() {
        try {
            IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "package");
            return Class.forName("android.content.pm.IPackageManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Calls a hidden method whose int/long flag types changed between Android versions. */
    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        for (Method m : target.getClass().getMethods()) {
            Class<?>[] types = m.getParameterTypes();
            if (!m.getName().equals(name) || types.length != args.length) continue;
            Object[] converted = new Object[args.length];
            for (int i = 0; i < args.length; i++) {
                converted[i] = types[i] == long.class && args[i] instanceof Integer ? (long) (Integer) args[i] : args[i];
            }
            return m.invoke(target, converted);
        }
        throw new NoSuchMethodException(name);
    }

    private static Resources resources(ApplicationInfo app) throws ReflectiveOperationException {
        Constructor<AssetManager> ctor = AssetManager.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        AssetManager assets = ctor.newInstance();
        Method add = AssetManager.class.getMethod("addAssetPath", String.class);
        add.invoke(assets, app.sourceDir);
        if (app.splitSourceDirs != null) for (String split : app.splitSourceDirs) add.invoke(assets, split);
        DisplayMetrics metrics = new DisplayMetrics();
        metrics.setToDefaults();
        metrics.densityDpi = DisplayMetrics.DENSITY_XHIGH;
        metrics.density = 2f;
        metrics.scaledDensity = 2f;
        Configuration config = new Configuration();
        config.setToDefaults();
        config.densityDpi = DisplayMetrics.DENSITY_XHIGH;
        config.setLocale(Locale.getDefault());
        config.uiMode = Configuration.UI_MODE_TYPE_TELEVISION | Configuration.UI_MODE_NIGHT_YES;
        return new Resources(assets, metrics, config);
    }

    private static byte[] render(Drawable d, int w, int h) {
        if (d == null) return new byte[0];
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(bitmap));
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, buf);
        bitmap.recycle();
        return buf.toByteArray();
    }
}
