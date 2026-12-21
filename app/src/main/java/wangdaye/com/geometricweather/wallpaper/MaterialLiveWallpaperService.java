package wangdaye.com.geometricweather.wallpaper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.service.wallpaper.WallpaperService;
import android.text.TextUtils;
import android.view.OrientationEventListener;
import android.view.SurfaceHolder;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.annotation.Size;
import androidx.core.content.res.ResourcesCompat;

import java.util.List;

import wangdaye.com.geometricweather.common.basic.models.Location;
import wangdaye.com.geometricweather.common.basic.models.weather.WeatherCode;
import wangdaye.com.geometricweather.common.utils.DisplayUtils;
import wangdaye.com.geometricweather.db.DatabaseHelper;
import wangdaye.com.geometricweather.settings.SettingsManager;
import wangdaye.com.geometricweather.theme.weatherView.WeatherView;
import wangdaye.com.geometricweather.theme.weatherView.WeatherViewController;
import wangdaye.com.geometricweather.theme.weatherView.materialWeatherView.DelayRotateController;
import wangdaye.com.geometricweather.theme.weatherView.materialWeatherView.IntervalComputer;
import wangdaye.com.geometricweather.theme.weatherView.materialWeatherView.MaterialWeatherView;
import wangdaye.com.geometricweather.theme.weatherView.materialWeatherView.WeatherImplementorFactory;

public class MaterialLiveWallpaperService extends WallpaperService {

    private enum DeviceOrientation {
        TOP, LEFT, BOTTOM, RIGHT
    }

    @Override
    public Engine onCreateEngine() {
        return new WeatherEngine();
    }

    private class WeatherEngine extends Engine {

        private final Object mSurfaceLock = new Object();

        private SurfaceHolder mHolder;
        @Nullable private IntervalComputer mIntervalComputer;
        @Nullable private MaterialWeatherView.RotateController[] mRotators;

        @Nullable private MaterialWeatherView.WeatherAnimationImplementor mImplementor;
        @Nullable private Drawable mBackground;

        private boolean mOpenGravitySensor;
        @Nullable private SensorManager mSensorManager;
        @Nullable private Sensor mGravitySensor;

        @Size(2) private int[] mSizes;
        @Size(2) private int[] mAdaptiveSize;
        private volatile float mRotation2D;
        private volatile float mRotation3D;

        @WeatherView.WeatherKindRule private int mWeatherKind;
        private boolean mDaytime;

        private volatile boolean mVisible;
        private volatile boolean mSurfaceValid;
        private volatile boolean mDestroyed;
        private long mFrameIntervalMs = 16L;

        private volatile DeviceOrientation mDeviceOrientation;

        @Nullable private HandlerThread mHandlerThread;
        @Nullable private Handler mHandler;

        private final SurfaceHolder.Callback mSurfaceCallback = new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                synchronized (mSurfaceLock) {
                    mSurfaceValid = true;
                    scheduleNextFrameLocked(0L);
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                synchronized (mSurfaceLock) {
                    mSurfaceValid = width > 0 && height > 0;
                    mSizes[0] = width;
                    mSizes[1] = height;

                    mAdaptiveSize[0] = DisplayUtils.getTabletListAdaptiveWidth(
                            getApplicationContext(),
                            mSizes[0]
                    );
                    mAdaptiveSize[1] = height;

                    setWeatherImplementorLocked();
                    scheduleNextFrameLocked(0L);
                }
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                synchronized (mSurfaceLock) {
                    mSurfaceValid = false;
                    if (mHandler != null) {
                        mHandler.removeCallbacks(mDrawableRunnable);
                    }
                }
            }
        };

        private final Runnable mDrawableRunnable = new Runnable() {

            @Override
            public void run() {
                long startMs = System.currentTimeMillis();
                synchronized (mSurfaceLock) {
                    if (!mVisible
                            || !mSurfaceValid
                            || mDestroyed
                            || mIntervalComputer == null
                            || mImplementor == null
                            || mBackground == null
                            || mRotators == null
                            || mHandler == null
                            || mHolder == null
                            || mHolder.getSurface() == null
                            || !mHolder.getSurface().isValid()) {
                        return;
                    }

                    mIntervalComputer.invalidate();

                    mRotators[0].updateRotation(mRotation2D, mIntervalComputer.getInterval());
                    mRotators[1].updateRotation(mRotation3D, mIntervalComputer.getInterval());

                    Canvas canvas = null;
                    try {
                        canvas = mHolder.lockCanvas();
                        if (canvas != null) {
                            if (mSizes[0] != canvas.getWidth()
                                    || mSizes[1] != canvas.getHeight()) {
                                mSizes[0] = canvas.getWidth();
                                mSizes[1] = canvas.getHeight();

                                mAdaptiveSize[0] = DisplayUtils.getTabletListAdaptiveWidth(
                                        getApplicationContext(),
                                        mSizes[0]
                                );
                                mAdaptiveSize[1] = mSizes[1];

                                mBackground.setBounds(0, 0, mSizes[0], mSizes[1]);
                            }

                            mBackground.draw(canvas);

                            canvas.save();
                            canvas.translate(
                                    (mSizes[0] - mAdaptiveSize[0]) / 2f,
                                    (mSizes[1] - mAdaptiveSize[1]) / 2f
                            );
                            mImplementor.updateData(
                                    mAdaptiveSize, (long) mIntervalComputer.getInterval(),
                                    (float) mRotators[0].getRotation(), (float) mRotators[1].getRotation()
                            );
                            mImplementor.draw(
                                    mAdaptiveSize,
                                    canvas,
                                    0,
                                    (float) mRotators[0].getRotation(),
                                    (float) mRotators[1].getRotation()
                            );
                            canvas.restore();
                        }
                    } catch (Throwable ignored) {
                        // Surface may be destroyed while drawing.
                    } finally {
                        if (canvas != null) {
                            try {
                                mHolder.unlockCanvasAndPost(canvas);
                            } catch (Throwable ignored) {
                                // Ignore if surface was released concurrently.
                            }
                        }
                    }

                    long elapsed = System.currentTimeMillis() - startMs;
                    long delay = Math.max(1L, mFrameIntervalMs - elapsed);
                    scheduleNextFrameLocked(delay);
                }
            }
        };

        private final SensorEventListener mGravityListener = new SensorEventListener() {

            @Override
            public void onSensorChanged(SensorEvent ev) {
                if (mOpenGravitySensor) {
                    float aX = ev.values[0];
                    float aY = ev.values[1];
                    float aZ = ev.values[2];
                    double g2D = Math.sqrt(aX * aX + aY * aY);
                    double g3D = Math.sqrt(aX * aX + aY * aY + aZ * aZ);
                    if (g2D == 0 || g3D == 0) {
                        return;
                    }
                    double cos2D = Math.max(Math.min(1, aY / g2D), -1);
                    double cos3D = Math.max(Math.min(1, g2D * (aY >= 0 ? 1 : -1) / g3D), -1);
                    float rot2D = (float) Math.toDegrees(Math.acos(cos2D)) * (aX >= 0 ? 1 : -1);
                    float rot3D = (float) Math.toDegrees(Math.acos(cos3D)) * (aZ >= 0 ? 1 : -1);

                    DeviceOrientation orientation = mDeviceOrientation;
                    if (orientation != null) {
                        switch (orientation) {
                            case TOP:
                                break;

                            case LEFT:
                                rot2D -= 90;
                                break;

                            case RIGHT:
                                rot2D += 90;
                                break;

                            case BOTTOM:
                                if (rot2D > 0) {
                                    rot2D -= 180;
                                } else {
                                    rot2D += 180;
                                }
                                break;
                        }
                    }

                    if (60 < Math.abs(rot3D) && Math.abs(rot3D) < 120) {
                        rot2D *= Math.abs(Math.abs(rot3D) - 90) / 30.0;
                    }
                    mRotation2D = rot2D;
                    mRotation3D = rot3D;
                } else {
                    mRotation2D = 0;
                    mRotation3D = 0;
                }
            }

            @Override
            public void onAccuracyChanged(Sensor sensor, int i) {
                // do nothing.
            }
        };

        private final OrientationEventListener mOrientationListener = new OrientationEventListener(getApplicationContext()) {
            @Override
            public void onOrientationChanged(int orientation) {
                mDeviceOrientation = getDeviceOrientation(orientation);
            }

            private DeviceOrientation getDeviceOrientation(int orientation) {
                if (DisplayUtils.isLandscape(getApplicationContext())) {
                    return (0 < orientation && orientation < 180)
                            ? DeviceOrientation.RIGHT : DeviceOrientation.LEFT;
                } else {
                    return (270 < orientation || orientation < 90)
                            ? DeviceOrientation.TOP : DeviceOrientation.BOTTOM;
                }
            }
        };

        private void scheduleNextFrameLocked(long delayMs) {
            if (mVisible && mSurfaceValid && !mDestroyed && mHandler != null) {
                mHandler.removeCallbacks(mDrawableRunnable);
                if (delayMs <= 0L) {
                    mHandler.post(mDrawableRunnable);
                } else {
                    mHandler.postDelayed(mDrawableRunnable, delayMs);
                }
            }
        }

        private void setWeather(@WeatherView.WeatherKindRule int weatherKind, boolean daytime) {
            mWeatherKind = weatherKind;
            mDaytime = daytime;
        }

        private void setWeatherImplementorLocked() {
            if (mAdaptiveSize[0] <= 0 || mAdaptiveSize[1] <= 0) {
                return;
            }
            mImplementor = WeatherImplementorFactory.getWeatherImplementor(
                    mWeatherKind,
                    mDaytime,
                    mAdaptiveSize
            );
            mRotators = new MaterialWeatherView.RotateController[] {
                    new DelayRotateController(mRotation2D),
                    new DelayRotateController(mRotation3D)
            };

            mBackground = ResourcesCompat.getDrawable(
                    getResources(),
                    WeatherImplementorFactory.getBackgroundId(mWeatherKind, mDaytime),
                    null
            );
            if (mBackground != null) {
                mBackground.setBounds(0, 0, mSizes[0], mSizes[1]);
            }
        }

        private void setIntervalComputerLocked() {
            if (mIntervalComputer == null) {
                mIntervalComputer = new IntervalComputer();
            } else {
                mIntervalComputer.reset();
            }
        }

        private void setOpenGravitySensor(boolean openGravitySensor) {
            mOpenGravitySensor = openGravitySensor;
        }

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            mDeviceOrientation = DeviceOrientation.TOP;
            mDestroyed = false;
            mSurfaceValid = false;
            mVisible = false;

            mHandlerThread = new HandlerThread(
                    "LiveWallpaper-" + System.currentTimeMillis(),
                    Process.THREAD_PRIORITY_FOREGROUND
            );
            mHandlerThread.start();
            mHandler = new Handler(mHandlerThread.getLooper());

            mSizes = new int[] {0, 0};
            mAdaptiveSize = new int[] {0, 0};

            mHolder = surfaceHolder;
            mHolder.addCallback(mSurfaceCallback);
            mHolder.setFormat(PixelFormat.RGBA_8888);

            mSensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
            if (mSensorManager != null) {
                mOpenGravitySensor = true;
                mGravitySensor = mSensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            }

            setWeather(WeatherView.WEATHER_KING_NULL, true);
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            if (mDestroyed && visible) {
                return;
            }
            if (mVisible != visible) {
                if (visible) {
                    mRotation2D = 0;
                    mRotation3D = 0;
                    if (mSensorManager != null && mGravitySensor != null) {
                        try {
                            mSensorManager.registerListener(
                                    mGravityListener,
                                    mGravitySensor,
                                    SensorManager.SENSOR_DELAY_FASTEST
                            );
                        } catch (Exception ignored) {
                        }
                    }
                    try {
                        if (mOrientationListener.canDetectOrientation()) {
                            mOrientationListener.enable();
                        }
                    } catch (Exception ignored) {
                    }

                    Location location = null;
                    try {
                        List<Location> locations = DatabaseHelper
                                .getInstance(MaterialLiveWallpaperService.this)
                                .readLocationList();
                        if (!locations.isEmpty()) {
                            location = locations.get(0);
                            location = Location.copy(
                                    location,
                                    DatabaseHelper
                                            .getInstance(MaterialLiveWallpaperService.this)
                                            .readWeather(location)
                            );
                        }
                    } catch (Exception ignored) {
                    }

                    LiveWallpaperConfigManager configManager = LiveWallpaperConfigManager.getInstance(
                            MaterialLiveWallpaperService.this
                    );
                    String weatherKind = configManager.getWeatherKind();
                    if ("auto".equals(weatherKind)) {
                        weatherKind = (location != null && location.getWeather() != null)
                                ? location.getWeather().getCurrent().getWeatherCode().getId()
                                : "clear";
                    }
                    String dayNightType = configManager.getDayNightType();
                    boolean daytime = true;
                    switch (dayNightType) {
                        case "auto":
                            daytime = location == null || location.isDaylight();
                            break;

                        case "day":
                            daytime = true;
                            break;

                        case "night":
                            daytime = false;
                            break;
                    }

                    float screenRefreshRate = 60f;
                    try {
                        WindowManager windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
                        if (windowManager != null && windowManager.getDefaultDisplay() != null) {
                            screenRefreshRate = windowManager.getDefaultDisplay().getRefreshRate();
                        }
                    } catch (Exception ignored) {
                    }
                    if (screenRefreshRate < 60f) {
                        screenRefreshRate = 60f;
                    }
                    mFrameIntervalMs = Math.max(8L, (long) (1000.0 / screenRefreshRate));

                    synchronized (mSurfaceLock) {
                        mVisible = true;
                        if (!TextUtils.isEmpty(weatherKind)) {
                            setWeather(
                                    WeatherViewController.getWeatherKind(
                                            WeatherCode.getInstance(weatherKind)
                                    ),
                                    daytime
                            );
                        }
                        setWeatherImplementorLocked();
                        setIntervalComputerLocked();
                        setOpenGravitySensor(
                                SettingsManager.getInstance(getApplicationContext()).isGravitySensorEnabled()
                        );
                        scheduleNextFrameLocked(0L);
                    }
                } else {
                    synchronized (mSurfaceLock) {
                        mVisible = false;
                        if (mHandler != null) {
                            mHandler.removeCallbacksAndMessages(null);
                        }
                    }
                    if (mSensorManager != null && mGravitySensor != null) {
                        try {
                            mSensorManager.unregisterListener(mGravityListener, mGravitySensor);
                        } catch (Exception ignored) {
                        }
                    }
                    try {
                        mOrientationListener.disable();
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        @Override
        public void onDestroy() {
            onVisibilityChanged(false);
            synchronized (mSurfaceLock) {
                mDestroyed = true;
                mSurfaceValid = false;
                if (mHandler != null) {
                    mHandler.removeCallbacksAndMessages(null);
                    mHandler = null;
                }
                if (mHolder != null) {
                    try {
                        mHolder.removeCallback(mSurfaceCallback);
                    } catch (Exception ignored) {
                    }
                }
            }
            if (mHandlerThread != null) {
                try {
                    mHandlerThread.quitSafely();
                } catch (Exception ignored) {
                    mHandlerThread.quit();
                }
                mHandlerThread = null;
            }
            super.onDestroy();
        }
    }
}
