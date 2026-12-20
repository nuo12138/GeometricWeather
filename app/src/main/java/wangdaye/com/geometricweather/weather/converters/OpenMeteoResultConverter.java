package wangdaye.com.geometricweather.weather.converters;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import wangdaye.com.geometricweather.common.basic.models.Location;
import wangdaye.com.geometricweather.common.basic.models.options.provider.WeatherSource;
import wangdaye.com.geometricweather.common.basic.models.weather.AirQuality;
import wangdaye.com.geometricweather.common.basic.models.weather.Alert;
import wangdaye.com.geometricweather.common.basic.models.weather.Astro;
import wangdaye.com.geometricweather.common.basic.models.weather.Base;
import wangdaye.com.geometricweather.common.basic.models.weather.Current;
import wangdaye.com.geometricweather.common.basic.models.weather.Daily;
import wangdaye.com.geometricweather.common.basic.models.weather.HalfDay;
import wangdaye.com.geometricweather.common.basic.models.weather.History;
import wangdaye.com.geometricweather.common.basic.models.weather.Hourly;
import wangdaye.com.geometricweather.common.basic.models.weather.Minutely;
import wangdaye.com.geometricweather.common.basic.models.weather.MoonPhase;
import wangdaye.com.geometricweather.common.basic.models.weather.Pollen;
import wangdaye.com.geometricweather.common.basic.models.weather.Precipitation;
import wangdaye.com.geometricweather.common.basic.models.weather.PrecipitationDuration;
import wangdaye.com.geometricweather.common.basic.models.weather.PrecipitationProbability;
import wangdaye.com.geometricweather.common.basic.models.weather.Temperature;
import wangdaye.com.geometricweather.common.basic.models.weather.UV;
import wangdaye.com.geometricweather.common.basic.models.weather.Weather;
import wangdaye.com.geometricweather.common.basic.models.weather.WeatherCode;
import wangdaye.com.geometricweather.common.basic.models.weather.Wind;
import wangdaye.com.geometricweather.common.basic.models.weather.WindDegree;
import wangdaye.com.geometricweather.common.utils.LanguageUtils;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoAirQualityResult;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoForecastResult;
import wangdaye.com.geometricweather.weather.json.openmeteo.OpenMeteoLocationResult;
import wangdaye.com.geometricweather.weather.services.WeatherService;

public class OpenMeteoResultConverter {

    @NonNull
    public static Location convert(@NonNull OpenMeteoLocationResult.Result r) {
        String country = r.country != null ? r.country : "";
        String province = r.admin1 != null ? r.admin1 : "";
        String name = r.name != null ? r.name : "";
        String city;
        String district;
        if (!TextUtils.isEmpty(r.admin2) && !r.admin2.equals(name)) {
            city = r.admin2;
            district = name;
        } else {
            city = name;
            district = "";
        }

        TimeZone tz = !TextUtils.isEmpty(r.timezone)
                ? TimeZone.getTimeZone(r.timezone)
                : TimeZone.getDefault();

        boolean isChina = !TextUtils.isEmpty(r.countryCode)
                && (r.countryCode.equalsIgnoreCase("CN")
                || r.countryCode.equalsIgnoreCase("HK")
                || r.countryCode.equalsIgnoreCase("MO")
                || r.countryCode.equalsIgnoreCase("TW"));

        return new Location(
                String.valueOf(r.id),
                (float) r.latitude,
                (float) r.longitude,
                tz,
                country,
                province,
                city,
                district,
                null,
                WeatherSource.OPEN_METEO,
                false,
                false,
                isChina
        );
    }

    @NonNull
    public static WeatherService.WeatherResultWrapper convert(
            Context context,
            Location location,
            OpenMeteoForecastResult forecastResult,
            @Nullable OpenMeteoAirQualityResult airQualityResult) {
        try {
            if (forecastResult == null || forecastResult.current == null) {
                return new WeatherService.WeatherResultWrapper(null);
            }

            long nowMillis = System.currentTimeMillis();
            long currentTimeSec = forecastResult.current.time > 0
                    ? forecastResult.current.time
                    : nowMillis / 1000L;
            Date publishDate = new Date(currentTimeSec * 1000L);

            int currentHourIdx = findClosestHourIndex(forecastResult.hourly, currentTimeSec);

            Double currentUv = getDoubleAt(forecastResult.hourly != null ? forecastResult.hourly.uvIndex : null, currentHourIdx);
            Double currentVisMeters = getDoubleAt(forecastResult.hourly != null ? forecastResult.hourly.visibility : null, currentHourIdx);
            Double currentDewPoint = getDoubleAt(forecastResult.hourly != null ? forecastResult.hourly.dewPoint2m : null, currentHourIdx);
            Double currentPop = getDoubleAt(forecastResult.hourly != null ? forecastResult.hourly.precipitationProbability : null, currentHourIdx);

            OpenMeteoForecastResult.CurrentBean cur = forecastResult.current;
            float windDir = cur.windDirection10m != null ? cur.windDirection10m.floatValue() : -1f;
            Float windSpeed = cur.windSpeed10m != null ? cur.windSpeed10m.floatValue() : null;

            AirQuality currentAqi = buildCurrentAirQuality(context, airQualityResult);
            Map<Long, Integer> dailyAqiMap = buildDailyAqiMap(airQualityResult, forecastResult.utcOffsetSeconds);

            long todayLocalDay = (currentTimeSec + forecastResult.utcOffsetSeconds) / 86400L;
            History yesterday = null;
            List<Daily> dailyList = new ArrayList<>();

            if (forecastResult.daily != null && forecastResult.daily.time != null) {
                OpenMeteoForecastResult.DailyBean d = forecastResult.daily;
                int size = d.time.size();
                for (int i = 0; i < size; i++) {
                    Long sec = d.time.get(i);
                    if (sec == null) continue;
                    long dayIndex = (sec + forecastResult.utcOffsetSeconds) / 86400L;

                    Integer maxT = toInt(getDoubleAt(d.temperature2mMax, i));
                    Integer minT = toInt(getDoubleAt(d.temperature2mMin, i));

                    if (dayIndex < todayLocalDay) {
                        if (maxT != null && minT != null) {
                            yesterday = new History(
                                    new Date(sec * 1000L),
                                    sec * 1000L,
                                    maxT,
                                    minT
                            );
                        }
                        continue;
                    }

                    Integer wCode = getIntAt(d.weatherCode, i);
                    String wText = getWeatherText(context, wCode);
                    WeatherCode code = getWeatherCode(wCode);

                    Float totalPrecip = toFloat(getDoubleAt(d.precipitationSum, i));
                    Float rainPrecip = sumNullable(
                            toFloat(getDoubleAt(d.rainSum, i)),
                            toFloat(getDoubleAt(d.showersSum, i))
                    );
                    Float snowPrecip = toFloat(getDoubleAt(d.snowfallSum, i));
                    Float precipProb = toFloat(getDoubleAt(d.precipitationProbabilityMax, i));
                    Float precipHours = toFloat(getDoubleAt(d.precipitationHours, i));
                    Float dayWindSpeed = toFloat(getDoubleAt(d.windSpeed10mMax, i));
                    float dayWindDir = d.windDirection10mDominant != null
                            && i < d.windDirection10mDominant.size()
                            && d.windDirection10mDominant.get(i) != null
                            ? d.windDirection10mDominant.get(i).floatValue()
                            : -1f;

                    Wind dailyWind = new Wind(
                            getWindDirection(context, dayWindDir),
                            new WindDegree(dayWindDir, dayWindDir < 0),
                            dayWindSpeed,
                            CommonConverter.getWindLevel(context, dayWindSpeed != null ? dayWindSpeed : 0f)
                    );

                    HalfDay dayHalf = new HalfDay(
                            wText,
                            wText,
                            code,
                            new Temperature(
                                    maxT != null ? maxT : 0,
                                    toInt(getDoubleAt(d.apparentTemperatureMax, i)),
                                    null, null, null, null, null
                            ),
                            new Precipitation(totalPrecip, null, rainPrecip, snowPrecip, null),
                            new PrecipitationProbability(precipProb, null, null, null, null),
                            new PrecipitationDuration(precipHours, null, null, null, null),
                            dailyWind,
                            null
                    );

                    HalfDay nightHalf = new HalfDay(
                            wText,
                            wText,
                            code,
                            new Temperature(
                                    minT != null ? minT : 0,
                                    toInt(getDoubleAt(d.apparentTemperatureMin, i)),
                                    null, null, null, null, null
                            ),
                            new Precipitation(totalPrecip, null, rainPrecip, snowPrecip, null),
                            new PrecipitationProbability(precipProb, null, null, null, null),
                            new PrecipitationDuration(precipHours, null, null, null, null),
                            dailyWind,
                            null
                    );

                    Date sunrise = getLongAt(d.sunrise, i) != null ? new Date(getLongAt(d.sunrise, i) * 1000L) : null;
                    Date sunset = getLongAt(d.sunset, i) != null ? new Date(getLongAt(d.sunset, i) * 1000L) : null;

                    float hoursOfSun = 0f;
                    Double daylightSec = getDoubleAt(d.daylightDuration, i);
                    if (daylightSec != null) {
                        hoursOfSun = (float) (daylightSec / 3600.0);
                    } else if (sunrise != null && sunset != null) {
                        hoursOfSun = (float) ((sunset.getTime() - sunrise.getTime()) / 3600000.0);
                    }

                    Integer dayAqiIdx = dailyAqiMap.get(dayIndex);
                    AirQuality dailyAqi = new AirQuality(
                            CommonConverter.getAqiQuality(context, dayAqiIdx),
                            dayAqiIdx,
                            null, null, null, null, null, null
                    );

                    Integer uvIdx = toInt(getDoubleAt(d.uvIndexMax, i));
                    UV dailyUv = new UV(uvIdx, getUvDescription(context, uvIdx), null);

                    dailyList.add(new Daily(
                            new Date(sec * 1000L),
                            sec * 1000L,
                            dayHalf,
                            nightHalf,
                            new Astro(sunrise, sunset),
                            new Astro(null, null),
                            new MoonPhase(null, null),
                            dailyAqi,
                            new Pollen(null, null, null, null, null, null, null, null, null, null, null, null),
                            dailyUv,
                            hoursOfSun
                    ));
                }
            }

            List<Hourly> hourlyList = buildHourlyList(context, forecastResult.hourly, currentTimeSec);

            Integer curUvIdx = toInt(currentUv);
            Float curRain = sumNullable(toFloat(cur.rain), toFloat(cur.showers));

            Current current = new Current(
                    getWeatherText(context, cur.weatherCode),
                    getWeatherCode(cur.weatherCode),
                    new Temperature(
                            cur.temperature2m != null ? (int) Math.round(cur.temperature2m) : 0,
                            toInt(cur.apparentTemperature),
                            null, null, null, null, null
                    ),
                    new Precipitation(
                            toFloat(cur.precipitation),
                            null,
                            curRain,
                            toFloat(cur.snowfall),
                            null
                    ),
                    new PrecipitationProbability(
                            toFloat(currentPop),
                            null, null, null, null
                    ),
                    new Wind(
                            getWindDirection(context, windDir),
                            new WindDegree(windDir, windDir < 0),
                            windSpeed,
                            CommonConverter.getWindLevel(context, windSpeed != null ? windSpeed : 0f)
                    ),
                    new UV(curUvIdx, getUvDescription(context, curUvIdx), null),
                    currentAqi,
                    toFloat(cur.relativeHumidity2m),
                    toFloat(cur.surfacePressure),
                    currentVisMeters != null ? (float) (currentVisMeters / 1000.0) : null,
                    toInt(currentDewPoint),
                    cur.cloudCover,
                    null,
                    null,
                    null
            );

            Weather weather = new Weather(
                    new Base(
                            location.getCityId(),
                            nowMillis,
                            publishDate,
                            publishDate.getTime(),
                            new Date(nowMillis),
                            nowMillis
                    ),
                    current,
                    yesterday,
                    dailyList,
                    hourlyList,
                    new ArrayList<Minutely>(),
                    new ArrayList<Alert>()
            );
            return new WeatherService.WeatherResultWrapper(weather);
        } catch (Exception e) {
            e.printStackTrace();
            return new WeatherService.WeatherResultWrapper(null);
        }
    }

    private static List<Hourly> buildHourlyList(Context context,
                                                @Nullable OpenMeteoForecastResult.HourlyBean h,
                                                long currentTimeSec) {
        List<Hourly> hourlyList = new ArrayList<>();
        if (h == null || h.time == null) {
            return hourlyList;
        }
        long startThreshold = currentTimeSec - 3599L;
        int size = h.time.size();
        for (int i = 0; i < size && hourlyList.size() < 48; i++) {
            Long sec = h.time.get(i);
            if (sec == null || sec < startThreshold) {
                continue;
            }
            Date date = new Date(sec * 1000L);
            Integer isDayVal = getIntAt(h.isDay, i);
            boolean daylight = isDayVal == null || isDayVal == 1;
            Integer wCode = getIntAt(h.weatherCode, i);

            Float hWindSpeed = toFloat(getDoubleAt(h.windSpeed10m, i));
            Double hWindDirVal = getDoubleAt(h.windDirection10m, i);
            float hWindDir = hWindDirVal != null ? hWindDirVal.floatValue() : -1f;

            Integer uvIdx = toInt(getDoubleAt(h.uvIndex, i));
            Float rain = sumNullable(toFloat(getDoubleAt(h.rain, i)), toFloat(getDoubleAt(h.showers, i)));

            hourlyList.add(new Hourly(
                    date,
                    date.getTime(),
                    daylight,
                    getWeatherText(context, wCode),
                    getWeatherCode(wCode),
                    new Temperature(
                            toInt(getDoubleAt(h.temperature2m, i)) != null
                                    ? toInt(getDoubleAt(h.temperature2m, i))
                                    : 0,
                            toInt(getDoubleAt(h.apparentTemperature, i)),
                            null, null, null, null, null
                    ),
                    new Precipitation(
                            toFloat(getDoubleAt(h.precipitation, i)),
                            null,
                            rain,
                            toFloat(getDoubleAt(h.snowfall, i)),
                            null
                    ),
                    new PrecipitationProbability(
                            toFloat(getDoubleAt(h.precipitationProbability, i)),
                            null, null, null, null
                    ),
                    new Wind(
                            getWindDirection(context, hWindDir),
                            new WindDegree(hWindDir, hWindDir < 0),
                            hWindSpeed,
                            CommonConverter.getWindLevel(context, hWindSpeed != null ? hWindSpeed : 0f)
                    ),
                    new UV(uvIdx, getUvDescription(context, uvIdx), null)
            ));
        }
        return hourlyList;
    }

    private static AirQuality buildCurrentAirQuality(Context context,
                                                     @Nullable OpenMeteoAirQualityResult aqi) {
        if (aqi == null || aqi.current == null) {
            return new AirQuality(null, null, null, null, null, null, null, null);
        }
        OpenMeteoAirQualityResult.CurrentBean c = aqi.current;
        Integer index = toInt(c.usAqi);
        Float coMg = c.carbonMonoxide != null ? (float) (c.carbonMonoxide / 1000.0) : null;
        return new AirQuality(
                CommonConverter.getAqiQuality(context, index),
                index,
                toFloat(c.pm25),
                toFloat(c.pm10),
                toFloat(c.sulphurDioxide),
                toFloat(c.nitrogenDioxide),
                toFloat(c.ozone),
                coMg
        );
    }

    private static Map<Long, Integer> buildDailyAqiMap(@Nullable OpenMeteoAirQualityResult aqi,
                                                       int utcOffsetSeconds) {
        Map<Long, Integer> map = new HashMap<>();
        if (aqi == null || aqi.hourly == null || aqi.hourly.time == null || aqi.hourly.usAqi == null) {
            return map;
        }
        int size = Math.min(aqi.hourly.time.size(), aqi.hourly.usAqi.size());
        for (int i = 0; i < size; i++) {
            Long sec = aqi.hourly.time.get(i);
            Double val = aqi.hourly.usAqi.get(i);
            if (sec == null || val == null) continue;
            long dayIndex = (sec + utcOffsetSeconds) / 86400L;
            int intVal = (int) Math.round(val);
            Integer existing = map.get(dayIndex);
            if (existing == null || intVal > existing) {
                map.put(dayIndex, intVal);
            }
        }
        return map;
    }

    private static int findClosestHourIndex(@Nullable OpenMeteoForecastResult.HourlyBean h, long currentTimeSec) {
        if (h == null || h.time == null || h.time.isEmpty()) {
            return -1;
        }
        int bestIdx = 0;
        long bestDiff = Long.MAX_VALUE;
        for (int i = 0; i < h.time.size(); i++) {
            Long t = h.time.get(i);
            if (t == null) continue;
            long diff = Math.abs(t - currentTimeSec);
            if (diff < bestDiff) {
                bestDiff = diff;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static boolean isZh(Context context) {
        try {
            String lang = LanguageUtils.getCurrentLocale(context).getLanguage();
            return lang != null && lang.toLowerCase().startsWith("zh");
        } catch (Exception e) {
            return false;
        }
    }

    private static WeatherCode getWeatherCode(@Nullable Integer code) {
        if (code == null) {
            return WeatherCode.CLOUDY;
        }
        switch (code) {
            case 0:
            case 1:
                return WeatherCode.CLEAR;
            case 2:
                return WeatherCode.PARTLY_CLOUDY;
            case 3:
                return WeatherCode.CLOUDY;
            case 45:
            case 48:
                return WeatherCode.FOG;
            case 51:
            case 53:
            case 55:
            case 61:
            case 63:
            case 65:
            case 80:
            case 81:
            case 82:
                return WeatherCode.RAIN;
            case 56:
            case 57:
            case 66:
            case 67:
                return WeatherCode.SLEET;
            case 71:
            case 73:
            case 75:
            case 77:
            case 85:
            case 86:
                return WeatherCode.SNOW;
            case 95:
                return WeatherCode.THUNDERSTORM;
            case 96:
            case 99:
                return WeatherCode.HAIL;
            default:
                return WeatherCode.CLOUDY;
        }
    }

    private static String getWeatherText(Context context, @Nullable Integer code) {
        boolean zh = isZh(context);
        if (code == null) {
            return zh ? "多云" : "Cloudy";
        }
        switch (code) {
            case 0:
                return zh ? "晴" : "Clear";
            case 1:
                return zh ? "晴间少云" : "Mainly clear";
            case 2:
                return zh ? "多云" : "Partly cloudy";
            case 3:
                return zh ? "阴" : "Overcast";
            case 45:
                return zh ? "雾" : "Fog";
            case 48:
                return zh ? "冻雾" : "Rime fog";
            case 51:
                return zh ? "小毛毛雨" : "Light drizzle";
            case 53:
                return zh ? "毛毛雨" : "Drizzle";
            case 55:
                return zh ? "浓毛毛雨" : "Dense drizzle";
            case 56:
            case 57:
                return zh ? "冻毛毛雨" : "Freezing drizzle";
            case 61:
                return zh ? "小雨" : "Light rain";
            case 63:
                return zh ? "中雨" : "Moderate rain";
            case 65:
                return zh ? "大雨" : "Heavy rain";
            case 66:
            case 67:
                return zh ? "冻雨" : "Freezing rain";
            case 71:
                return zh ? "小雪" : "Light snow";
            case 73:
                return zh ? "中雪" : "Moderate snow";
            case 75:
                return zh ? "大雪" : "Heavy snow";
            case 77:
                return zh ? "米雪" : "Snow grains";
            case 80:
                return zh ? "小阵雨" : "Light showers";
            case 81:
                return zh ? "阵雨" : "Showers";
            case 82:
                return zh ? "强阵雨" : "Heavy showers";
            case 85:
                return zh ? "小阵雪" : "Light snow showers";
            case 86:
                return zh ? "强阵雪" : "Heavy snow showers";
            case 95:
                return zh ? "雷阵雨" : "Thunderstorm";
            case 96:
            case 99:
                return zh ? "雷阵雨伴有冰雹" : "Thunderstorm with hail";
            default:
                return zh ? "多云" : "Cloudy";
        }
    }

    private static String getWindDirection(Context context, float degree) {
        boolean zh = isZh(context);
        if (degree < 0) {
            return zh ? "无风向" : "Calm";
        }
        float d = ((degree % 360f) + 360f) % 360f;
        if (22.5f < d && d <= 67.5f) {
            return zh ? "东北风" : "NE";
        } else if (67.5f < d && d <= 112.5f) {
            return zh ? "东风" : "E";
        } else if (112.5f < d && d <= 157.5f) {
            return zh ? "东南风" : "SE";
        } else if (157.5f < d && d <= 202.5f) {
            return zh ? "南风" : "S";
        } else if (202.5f < d && d <= 247.5f) {
            return zh ? "西南风" : "SW";
        } else if (247.5f < d && d <= 292.5f) {
            return zh ? "西风" : "W";
        } else if (292.5f < d && d <= 337.5f) {
            return zh ? "西北风" : "NW";
        } else {
            return zh ? "北风" : "N";
        }
    }

    @Nullable
    private static String getUvDescription(Context context, @Nullable Integer index) {
        if (index == null) {
            return null;
        }
        boolean zh = isZh(context);
        if (index <= 2) {
            return zh ? "最弱" : "Low";
        } else if (index <= 5) {
            return zh ? "中等" : "Moderate";
        } else if (index <= 7) {
            return zh ? "强" : "High";
        } else if (index <= 10) {
            return zh ? "很强" : "Very High";
        } else {
            return zh ? "极强" : "Extreme";
        }
    }

    @Nullable
    private static Integer toInt(@Nullable Double v) {
        return v == null ? null : (int) Math.round(v);
    }

    @Nullable
    private static Float toFloat(@Nullable Double v) {
        return v == null ? null : v.floatValue();
    }

    @Nullable
    private static Float sumNullable(@Nullable Float a, @Nullable Float b) {
        if (a == null && b == null) return null;
        return (a != null ? a : 0f) + (b != null ? b : 0f);
    }

    @Nullable
    private static Double getDoubleAt(@Nullable List<Double> list, int index) {
        if (list == null || index < 0 || index >= list.size()) return null;
        return list.get(index);
    }

    @Nullable
    private static Integer getIntAt(@Nullable List<Integer> list, int index) {
        if (list == null || index < 0 || index >= list.size()) return null;
        return list.get(index);
    }

    @Nullable
    private static Long getLongAt(@Nullable List<Long> list, int index) {
        if (list == null || index < 0 || index >= list.size()) return null;
        return list.get(index);
    }
}
