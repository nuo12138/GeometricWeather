package wangdaye.com.geometricweather.weather.services;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import javax.inject.Inject;

import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;
import io.reactivex.disposables.CompositeDisposable;
import wangdaye.com.geometricweather.common.basic.models.ChineseCity;
import wangdaye.com.geometricweather.common.basic.models.Location;
import wangdaye.com.geometricweather.common.basic.models.options.provider.WeatherSource;
import wangdaye.com.geometricweather.common.rxjava.BaseObserver;
import wangdaye.com.geometricweather.common.rxjava.ObserverContainer;
import wangdaye.com.geometricweather.common.rxjava.SchedulerTransformer;
import wangdaye.com.geometricweather.common.utils.LanguageUtils;
import wangdaye.com.geometricweather.db.DatabaseHelper;
import wangdaye.com.geometricweather.weather.apis.OpenMeteoAirQualityApi;
import wangdaye.com.geometricweather.weather.apis.OpenMeteoGeocodingApi;
import wangdaye.com.geometricweather.weather.apis.OpenMeteoWeatherApi;
import wangdaye.com.geometricweather.weather.converters.OpenMeteoResultConverter;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoAirQualityResult;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoForecastResult;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoLocationResult;

public class OpenMeteoWeatherService extends WeatherService {

    private static final String CURRENT_PARAMS =
            "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,"
                    + "precipitation,rain,showers,snowfall,weather_code,cloud_cover,"
                    + "surface_pressure,wind_speed_10m,wind_direction_10m";

    private static final String HOURLY_PARAMS =
            "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,"
                    + "precipitation_probability,precipitation,rain,showers,snowfall,"
                    + "weather_code,surface_pressure,cloud_cover,visibility,"
                    + "wind_speed_10m,wind_direction_10m,uv_index,is_day";

    private static final String DAILY_PARAMS =
            "weather_code,temperature_2m_max,temperature_2m_min,"
                    + "apparent_temperature_max,apparent_temperature_min,"
                    + "sunrise,sunset,daylight_duration,uv_index_max,"
                    + "precipitation_sum,rain_sum,showers_sum,snowfall_sum,"
                    + "precipitation_hours,precipitation_probability_max,"
                    + "wind_speed_10m_max,wind_direction_10m_dominant";

    private static final String AQI_CURRENT_PARAMS =
            "us_aqi,pm10,pm2_5,carbon_monoxide,nitrogen_dioxide,sulphur_dioxide,ozone";

    private static final String AQI_HOURLY_PARAMS = "us_aqi,pm10,pm2_5";

    private static class EmptyAirQualityResult extends OpenMeteoAirQualityResult {
    }

    private final OpenMeteoWeatherApi mWeatherApi;
    private final OpenMeteoAirQualityApi mAirQualityApi;
    private final OpenMeteoGeocodingApi mGeocodingApi;
    private final CompositeDisposable mCompositeDisposable;

    @Inject
    public OpenMeteoWeatherService(OpenMeteoWeatherApi weatherApi,
                                   OpenMeteoAirQualityApi airQualityApi,
                                   OpenMeteoGeocodingApi geocodingApi,
                                   CompositeDisposable disposable) {
        mWeatherApi = weatherApi;
        mAirQualityApi = airQualityApi;
        mGeocodingApi = geocodingApi;
        mCompositeDisposable = disposable;
    }

    @Override
    public void requestWeather(Context context, Location location, @NonNull RequestWeatherCallback callback) {
        Observable<OpenMeteoForecastResult> forecast = mWeatherApi.getForecast(
                location.getLatitude(),
                location.getLongitude(),
                CURRENT_PARAMS,
                HOURLY_PARAMS,
                DAILY_PARAMS,
                "kmh",
                "unixtime",
                "auto",
                1,
                15
        );

        Observable<OpenMeteoAirQualityResult> airQuality = mAirQualityApi.getAirQuality(
                location.getLatitude(),
                location.getLongitude(),
                AQI_CURRENT_PARAMS,
                AQI_HOURLY_PARAMS,
                "unixtime",
                "auto",
                5
        ).onErrorResumeNext(
                Observable.just(new EmptyAirQualityResult())
        );

        Observable.zip(forecast, airQuality, (forecastResult, aqiResult) ->
                OpenMeteoResultConverter.convert(
                        context,
                        location,
                        forecastResult,
                        aqiResult instanceof EmptyAirQualityResult ? null : aqiResult
                )
        ).compose(SchedulerTransformer.create())
                .subscribe(new ObserverContainer<>(mCompositeDisposable, new BaseObserver<WeatherResultWrapper>() {
                    @Override
                    public void onSucceed(WeatherResultWrapper wrapper) {
                        if (wrapper.result != null) {
                            callback.requestWeatherSuccess(
                                    Location.copy(location, wrapper.result)
                            );
                        } else {
                            onFailed();
                        }
                    }

                    @Override
                    public void onFailed() {
                        callback.requestWeatherFailed(location);
                    }
                }));
    }

    @NonNull
    @Override
    public List<Location> requestLocation(Context context, String query) {
        List<Location> locationList = new ArrayList<>();
        if (TextUtils.isEmpty(query)) {
            return locationList;
        }

        String lang = LanguageUtils.isChinese(query)
                ? "zh"
                : LanguageUtils.getCurrentLocale(context).getLanguage();
        if (TextUtils.isEmpty(lang)) {
            lang = "zh";
        }

        try {
            OpenMeteoLocationResult result = mGeocodingApi.callWeatherLocation(
                    query.trim(),
                    20,
                    lang,
                    "json"
            ).execute().body();

            if (result != null && result.results != null) {
                for (OpenMeteoLocationResult.Result r : result.results) {
                    locationList.add(OpenMeteoResultConverter.convert(r));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Fallback to built-in Chinese city database so every Chinese county/district is searchable.
        if (locationList.isEmpty() && LanguageUtils.isChinese(query)) {
            try {
                DatabaseHelper.getInstance(context).ensureChineseCityList(context);
                List<ChineseCity> cityList = DatabaseHelper.getInstance(context).readChineseCityList(query);
                for (ChineseCity c : cityList) {
                    Location cnLoc = c.toLocation();
                    locationList.add(Location.copy(cnLoc, WeatherSource.OPEN_METEO));
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        return locationList;
    }

    @Override
    public void requestLocation(Context context, Location location, @NonNull RequestLocationCallback callback) {
        Observable.create((ObservableOnSubscribe<List<Location>>) emitter -> {
            List<Location> resultList = new ArrayList<>();
            float lat = location.getLatitude();
            float lon = location.getLongitude();

            // 1. Try Android Geocoder first.
            try {
                if (Geocoder.isPresent()) {
                    Locale locale = LanguageUtils.getCurrentLocale(context);
                    Geocoder geocoder = new Geocoder(context, locale != null ? locale : Locale.getDefault());
                    List<Address> addresses = geocoder.getFromLocation(lat, lon, 1);
                    if (addresses != null && !addresses.isEmpty()) {
                        Address addr = addresses.get(0);
                        String country = addr.getCountryName() != null ? addr.getCountryName() : "";
                        String province = addr.getAdminArea() != null ? addr.getAdminArea() : "";
                        String city = addr.getLocality() != null
                                ? addr.getLocality()
                                : (addr.getSubAdminArea() != null ? addr.getSubAdminArea() : "");
                        String district = addr.getSubLocality() != null ? addr.getSubLocality() : "";
                        boolean isChina = "CN".equalsIgnoreCase(addr.getCountryCode())
                                || "HK".equalsIgnoreCase(addr.getCountryCode())
                                || "MO".equalsIgnoreCase(addr.getCountryCode())
                                || "TW".equalsIgnoreCase(addr.getCountryCode());
                        if (!TextUtils.isEmpty(city) || !TextUtils.isEmpty(district) || !TextUtils.isEmpty(province)) {
                            resultList.add(new Location(
                                    String.format(Locale.US, "%.4f,%.4f", lat, lon),
                                    lat,
                                    lon,
                                    TimeZone.getDefault(),
                                    country,
                                    province,
                                    city,
                                    district,
                                    null,
                                    WeatherSource.OPEN_METEO,
                                    true,
                                    false,
                                    isChina
                            ));
                        }
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }

            // 2. Offline fallback for China using built-in Chinese city database (works without GMS).
            if (resultList.isEmpty() && lat >= 18f && lat <= 54f && lon >= 73f && lon <= 136f) {
                try {
                    DatabaseHelper.getInstance(context).ensureChineseCityList(context);
                    ChineseCity chineseCity = DatabaseHelper.getInstance(context).readChineseCity(lat, lon);
                    if (chineseCity != null) {
                        Location cnLoc = chineseCity.toLocation();
                        resultList.add(new Location(
                                String.format(Locale.US, "%.4f,%.4f", lat, lon),
                                lat,
                                lon,
                                TimeZone.getTimeZone("Asia/Shanghai"),
                                cnLoc.getCountry(),
                                cnLoc.getProvince(),
                                cnLoc.getCity(),
                                cnLoc.getDistrict(),
                                null,
                                WeatherSource.OPEN_METEO,
                                true,
                                false,
                                true
                        ));
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            // 3. Final fallback using raw coordinates so weather fetching still succeeds.
            if (resultList.isEmpty()) {
                resultList.add(new Location(
                        String.format(Locale.US, "%.4f,%.4f", lat, lon),
                        lat,
                        lon,
                        TimeZone.getDefault(),
                        "",
                        "",
                        String.format(Locale.US, "%.2f, %.2f", lat, lon),
                        "",
                        null,
                        WeatherSource.OPEN_METEO,
                        true,
                        false,
                        false
                ));
            }

            emitter.onNext(resultList);
        }).compose(SchedulerTransformer.create())
                .subscribe(new ObserverContainer<>(mCompositeDisposable, new BaseObserver<List<Location>>() {
                    @Override
                    public void onSucceed(List<Location> locations) {
                        if (locations != null && !locations.isEmpty()) {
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
