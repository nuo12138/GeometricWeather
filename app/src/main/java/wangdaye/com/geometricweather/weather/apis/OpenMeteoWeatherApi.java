package wangdaye.com.geometricweather.weather.apis;

import io.reactivex.Observable;
import retrofit2.http.GET;
import retrofit2.http.Query;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoForecastResult;

public interface OpenMeteoWeatherApi {

    @GET("v1/forecast")
    Observable<OpenMeteoForecastResult> getForecast(
            @Query("latitude") double latitude,
            @Query("longitude") double longitude,
            @Query("current") String current,
            @Query("hourly") String hourly,
            @Query("daily") String daily,
            @Query("wind_speed_unit") String windSpeedUnit,
            @Query("timeformat") String timeFormat,
            @Query("timezone") String timezone,
            @Query("past_days") int pastDays,
            @Query("forecast_days") int forecastDays
    );
}
