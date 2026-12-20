package wangdaye.com.geometricweather.weather.json.openmeteo;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class OpenMeteoLocationResult {

    public List<Result> results;

    public static class Result {
        public long id;
        public String name;
        public double latitude;
        public double longitude;
        @SerializedName("country_code")
        public String countryCode;
        public String timezone;
        public String country;
        public String admin1;
        public String admin2;
        public String admin3;
    }
}
