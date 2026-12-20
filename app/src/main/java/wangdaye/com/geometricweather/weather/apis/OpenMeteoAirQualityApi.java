package wangdaye.com.geometricweather.weather.apis;

import io.reactivex.Observable;
import retrofit2.http.GET;
import retrofit2.http.Query;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoAirQualityResult;

public interface OpenMeteoAirQualityApi {

    @GET("v1/air-quality")
    Observable<OpenMeteoAirQualityResult> getAirQuality(
            @Query("latitude") double latitude,
            @Query("longitude") double longitude,
            @Query("current") String current,
            @Query("hourly") String hourly,
            @Query("timeformat") String timeFormat,
            @Query("timezone") String timezone,
            @Query("forecast_days") int forecastDays
    );
}
