package wangdaye.com.geometricweather.weather.apis;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Query;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoLocationResult;

public interface OpenMeteoGeocodingApi {

    @GET("v1/search")
    Call<OpenMeteoLocationResult> callWeatherLocation(
            @Query("name") String name,
            @Query("count") int count,
            @Query("language") String language,
            @Query("format") String format
    );
}
