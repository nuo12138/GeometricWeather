package wangdaye.com.geometricweather.weather.json.openmeteo;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class OpenMeteoAirQualityResult {

    public CurrentBean current;
    public HourlyBean hourly;

    public static class CurrentBean {
        public long time;
        @SerializedName("us_aqi")
        public Double usAqi;
        public Double pm10;
        @SerializedName("pm2_5")
        public Double pm25;
        @SerializedName("carbon_monoxide")
        public Double carbonMonoxide;
        @SerializedName("nitrogen_dioxide")
        public Double nitrogenDioxide;
        @SerializedName("sulphur_dioxide")
        public Double sulphurDioxide;
        public Double ozone;
    }

    public static class HourlyBean {
        public List<Long> time;
        @SerializedName("us_aqi")
        public List<Double> usAqi;
        public List<Double> pm10;
        @SerializedName("pm2_5")
        public List<Double> pm25;
    }
}
