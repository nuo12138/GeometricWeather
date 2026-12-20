package wangdaye.com.geometricweather.weather.json.openmeteo;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class OpenMeteoForecastResult {

    public double latitude;
    public double longitude;
    @SerializedName("utc_offset_seconds")
    public int utcOffsetSeconds;
    public String timezone;
    @SerializedName("timezone_abbreviation")
    public String timezoneAbbreviation;
    public CurrentBean current;
    public HourlyBean hourly;
    public DailyBean daily;

    public static class CurrentBean {
        public long time;
        @SerializedName("temperature_2m")
        public Double temperature2m;
        @SerializedName("relative_humidity_2m")
        public Double relativeHumidity2m;
        @SerializedName("apparent_temperature")
        public Double apparentTemperature;
        @SerializedName("is_day")
        public Integer isDay;
        public Double precipitation;
        public Double rain;
        public Double showers;
        public Double snowfall;
        @SerializedName("weather_code")
        public Integer weatherCode;
        @SerializedName("cloud_cover")
        public Integer cloudCover;
        @SerializedName("surface_pressure")
        public Double surfacePressure;
        @SerializedName("wind_speed_10m")
        public Double windSpeed10m;
        @SerializedName("wind_direction_10m")
        public Double windDirection10m;
    }

    public static class HourlyBean {
        public List<Long> time;
        @SerializedName("temperature_2m")
        public List<Double> temperature2m;
        @SerializedName("apparent_temperature")
        public List<Double> apparentTemperature;
        @SerializedName("relative_humidity_2m")
        public List<Double> relativeHumidity2m;
        @SerializedName("dew_point_2m")
        public List<Double> dewPoint2m;
        @SerializedName("precipitation_probability")
        public List<Double> precipitationProbability;
        public List<Double> precipitation;
        public List<Double> rain;
        public List<Double> showers;
        public List<Double> snowfall;
        @SerializedName("weather_code")
        public List<Integer> weatherCode;
        @SerializedName("surface_pressure")
        public List<Double> surfacePressure;
        @SerializedName("cloud_cover")
        public List<Integer> cloudCover;
        public List<Double> visibility;
        @SerializedName("wind_speed_10m")
        public List<Double> windSpeed10m;
        @SerializedName("wind_direction_10m")
        public List<Double> windDirection10m;
        @SerializedName("uv_index")
        public List<Double> uvIndex;
        @SerializedName("is_day")
        public List<Integer> isDay;
    }

    public static class DailyBean {
        public List<Long> time;
        @SerializedName("weather_code")
        public List<Integer> weatherCode;
        @SerializedName("temperature_2m_max")
        public List<Double> temperature2mMax;
        @SerializedName("temperature_2m_min")
        public List<Double> temperature2mMin;
        @SerializedName("apparent_temperature_max")
        public List<Double> apparentTemperatureMax;
        @SerializedName("apparent_temperature_min")
        public List<Double> apparentTemperatureMin;
        public List<Long> sunrise;
        public List<Long> sunset;
        @SerializedName("daylight_duration")
        public List<Double> daylightDuration;
        @SerializedName("uv_index_max")
        public List<Double> uvIndexMax;
        @SerializedName("precipitation_sum")
        public List<Double> precipitationSum;
        @SerializedName("rain_sum")
        public List<Double> rainSum;
        @SerializedName("showers_sum")
        public List<Double> showersSum;
        @SerializedName("snowfall_sum")
        public List<Double> snowfallSum;
        @SerializedName("precipitation_hours")
        public List<Double> precipitationHours;
        @SerializedName("precipitation_probability_max")
        public List<Double> precipitationProbabilityMax;
        @SerializedName("wind_speed_10m_max")
        public List<Double> windSpeed10mMax;
        @SerializedName("wind_direction_10m_dominant")
        public List<Double> windDirection10mDominant;
    }
}
