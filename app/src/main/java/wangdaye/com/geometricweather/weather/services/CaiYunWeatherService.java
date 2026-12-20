package wangdaye.com.geometricweather.weather.services;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;

import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;
import io.reactivex.disposables.CompositeDisposable;
import wangdaye.com.geometricweather.common.basic.models.ChineseCity;
import wangdaye.com.geometricweather.common.basic.models.Location;
import wangdaye.com.geometricweather.common.rxjava.BaseObserver;
import wangdaye.com.geometricweather.common.rxjava.ObserverContainer;
import wangdaye.com.geometricweather.common.rxjava.SchedulerTransformer;
import wangdaye.com.geometricweather.common.utils.LanguageUtils;
import wangdaye.com.geometricweather.db.DatabaseHelper;
import wangdaye.com.geometricweather.weather.apis.CaiYunApi;
import wangdaye.com.geometricweather.weather.converters.CaiyunResultConverter;
import wangdaye.com.geometricweather.weather.json.caiyun.CaiYunForecastResult;
import wangdaye.com.geometricweather.weather.json.caiyun.CaiYunMainlyResult;

public class CaiYunWeatherService extends WeatherService {

    private static final String TAG = "CaiYunWeatherService";

    private final CaiYunApi mApi;
    private final CompositeDisposable mCompositeDisposable;

    @Inject
    public CaiYunWeatherService(CaiYunApi cyApi, CompositeDisposable disposable) {
        mApi = cyApi;
        mCompositeDisposable = disposable;
    }

    @Nullable
    public static String resolveChineseCityId(Context context, Location location) {
        String id = location.getCityId();
        if (!TextUtils.isEmpty(id) && id.matches("\\d{9}")) {
            return id;
        }
        try {
            DatabaseHelper db = DatabaseHelper.getInstance(context);
            db.ensureChineseCityList(context);
            if (location.hasGeocodeInformation()) {
                ChineseCity city = db.readChineseCity(
                        formatLocationString(convertChinese(location.getProvince())),
                        formatLocationString(convertChinese(location.getCity())),
                        formatLocationString(convertChinese(location.getDistrict()))
                );
                if (city != null && !TextUtils.isEmpty(city.getCityId())) {
                    return city.getCityId();
                }
            }
            if (location.getLatitude() != 0f || location.getLongitude() != 0f) {
                ChineseCity city = db.readChineseCity(location.getLatitude(), location.getLongitude());
                if (city != null && !TextUtils.isEmpty(city.getCityId())) {
                    return city.getCityId();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to resolve Chinese cityId", e);
        }
        return null;
    }

    @Override
    public void requestWeather(Context context,
                               Location location, @NonNull RequestWeatherCallback callback) {
        Observable.fromCallable(() -> {
            String resolvedId = resolveChineseCityId(context, location);
            return resolvedId != null ? resolvedId : "";
        }).flatMap(cityId -> {
            if (TextUtils.isEmpty(cityId)) {
                return Observable.just(new WeatherResultWrapper(null));
            }
            String locationKey = "weathercn:" + cityId;
            Observable<CaiYunMainlyResult> mainly = mApi.getMainlyWeather(
                    String.valueOf(location.getLatitude()),
                    String.valueOf(location.getLongitude()),
                    location.isCurrentPosition(),
                    locationKey,
                    15,
                    "weather20151024",
                    "zUFJoAR2ZVrDy1vF3D07",
                    "V10.0.1.0.OAACNFH",
                    "10010002",
                    false,
                    false,
                    "gemini",
                    "",
                    "zh_cn"
            );
            Observable<CaiYunForecastResult> forecast = mApi.getForecastWeather(
                    String.valueOf(location.getLatitude()),
                    String.valueOf(location.getLongitude()),
                    "zh_cn",
                    false,
                    "weather20151024",
                    locationKey,
                    "zUFJoAR2ZVrDy1vF3D07"
            ).onErrorResumeNext(Observable.just(new CaiYunForecastResult()));

            return Observable.zip(mainly, forecast, (mainlyResult, forecastResult) ->
                    CaiyunResultConverter.convert(context, location, mainlyResult, forecastResult)
            );
        }).compose(SchedulerTransformer.create())
                .subscribe(new ObserverContainer<>(mCompositeDisposable, new BaseObserver<WeatherResultWrapper>() {
                    @Override
                    public void onSucceed(WeatherResultWrapper wrapper) {
                        if (wrapper != null && wrapper.result != null) {
                            callback.requestWeatherSuccess(
                                    Location.copy(location, wrapper.result)
                            );
                        } else {
                            Log.e(TAG, "CaiYun weather result is null for location=" + location.getCityId());
                            callback.requestWeatherFailed(location);
                        }
                    }

                    @Override
                    public void onFailed() {
                        Log.e(TAG, "CaiYun weather request failed for location=" + location.getCityId());
                        callback.requestWeatherFailed(location);
                    }
                }));
    }

    @NonNull
    @Override
    public List<Location> requestLocation(Context context, String query) {
        if (TextUtils.isEmpty(query)) {
            return new ArrayList<>();
        }
        String trimmed = convertChinese(query.trim());
        if (!LanguageUtils.isChinese(trimmed)) {
            return new ArrayList<>();
        }

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        db.ensureChineseCityList(context);

        List<ChineseCity> cityList = db.readChineseCityList(trimmed);
        if (cityList.isEmpty()) {
            String formatted = formatLocationString(trimmed);
            if (!TextUtils.isEmpty(formatted) && !formatted.equals(trimmed)) {
                cityList = db.readChineseCityList(formatted);
            }
        }

        List<Location> locationList = new ArrayList<>();
        for (ChineseCity c : cityList) {
            locationList.add(c.toLocation());
        }

        return locationList;
    }

    @Override
    public void requestLocation(Context context, Location location, @NonNull RequestLocationCallback callback) {

        final boolean hasGeocodeInformation = location.hasGeocodeInformation();

        Observable.create((ObservableOnSubscribe<List<Location>>) emitter -> {
            DatabaseHelper.getInstance(context).ensureChineseCityList(context);
            List<Location> locationList = new ArrayList<>();

            if (hasGeocodeInformation) {
                ChineseCity chineseCity = DatabaseHelper.getInstance(context).readChineseCity(
                        formatLocationString(convertChinese(location.getProvince())),
                        formatLocationString(convertChinese(location.getCity())),
                        formatLocationString(convertChinese(location.getDistrict()))
                );
                if (chineseCity != null) {
                    locationList.add(chineseCity.toLocation());
                }
            }
            if (locationList.size() > 0) {
                emitter.onNext(locationList);
                return;
            }

            ChineseCity chineseCity = DatabaseHelper.getInstance(context).readChineseCity(
                    location.getLatitude(), location.getLongitude());
            if (chineseCity != null) {
                locationList.add(chineseCity.toLocation());
            }

            emitter.onNext(locationList);

        }).compose(SchedulerTransformer.create())
                .subscribe(new ObserverContainer<>(mCompositeDisposable, new BaseObserver<List<Location>>() {
                    @Override
                    public void onSucceed(List<Location> locations) {
                        if (locations.size() > 0) {
                            callback.requestLocationSuccess(location.getFormattedId(), locations);
                        } else {
                            onFailed();
                        }
                    }

                    @Override
                    public void onFailed() {
                        callback.requestLocationFailed(location.getFormattedId());
                    }
                }));
    }

    @Override
    public void cancel() {
        mCompositeDisposable.clear();
    }
}
