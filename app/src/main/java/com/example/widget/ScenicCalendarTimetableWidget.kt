package com.example.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontStyle
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.LhlTimetableApp
import com.example.MainActivity
import com.example.R
import com.example.data.local.WidgetMiddleTierMode
import com.example.data.local.WidgetRightCardMode
import com.example.data.remote.WeatherCodeMapper
import com.example.domain.model.DailyForecast
import com.example.domain.model.PeriodLiveStatus
import com.example.domain.model.ResolvedPeriod
import com.example.domain.model.TimetableCalculator
import com.example.notification.ReminderAlarmReceiver

class ScenicCalendarTimetableWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScenicCalendarTimetableWidget()
}

class RefreshScenicWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val app = context.applicationContext as? LhlTimetableApp ?: return
        runCatching { app.weatherRepository.refreshWeather() }
        runCatching { ReminderAlarmReceiver.rescheduleFromLocal(context, app) }
        WidgetUpdater.updateAllWidgets(context)
    }
}

class ScenicCalendarTimetableWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialTick = WidgetUpdater.refreshTick.value
        val initialData = WidgetDataBuilder.load(context)
        provideContent {
            val tick by WidgetUpdater.refreshTick.collectAsState()
            var data by remember { mutableStateOf(initialData) }
            LaunchedEffect(tick) {
                if (tick != initialTick) {
                    data = WidgetDataBuilder.load(context)
                }
            }
            ScenicCalendarTimetableContent(data)
        }
    }
}

/**
 * Widget 5 (Transparent Wallpaper-Blended Scenic Style inspired by Images 5 & 6):
 * - Tier 1: Hero Temperature + High/Low Glass Capsules (`☀ 26°C` / `🌙 20°C`) + Volumetric 3D Sun/Cloud +
 *   2026 Display Header + Dual Tear-Off Cards (`THG 12 | 01` & Configurable Right Card: `TUẦN | 13` / `H.NAY | T3` / `TIẾT | 03`)
 *   + Two-Tone Lunar Capsule (`23/10 | Bính Ngọ`).
 * - Tier 2: Configurable Middle Tier (5-Day 3D Forecast Strip, 7-Day Solar/Lunar Week Strip, or Hidden for max Timetable rows).
 * - Tier 3: Personal Today's Timetable rendered in Image 5 & 6 Event-Pill Style + Optional Daily Inspirational Quote footer.
 */
@Composable
private fun ScenicCalendarTimetableContent(data: WidgetRenderData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val palette = data.palette
    val isTransparent = palette.isFullyTransparent

    val openTodayAction = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TODAY)
        }
    )

    val openCalendarAction = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_CALENDAR)
        }
    )

    val openTimetableAction = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TIMETABLE)
        }
    )

    val rootBgModifier = if (isTransparent) {
        GlanceModifier
    } else {
        GlanceModifier.cornerRadius(data.cornerRadiusDp.dp).background(palette.backgroundColor)
    }

    val isNarrow = size.width > 0.dp && size.width < 245.dp
    val isCompactHeight = size.height > 0.dp && size.height < 235.dp
    val isTall = size.height == 0.dp || size.height >= 295.dp

    val middleTierVisible = data.middleTierMode != WidgetMiddleTierMode.HIDDEN &&
        (size.height == 0.dp || size.height >= 190.dp)

    val maxPeriodRows = when {
        data.middleTierMode == WidgetMiddleTierMode.HIDDEN -> if (isCompactHeight) 3 else 5
        isCompactHeight -> 2
        size.height >= 340.dp -> 4
        else -> 3
    }

    val outerPadH = if (isTransparent) 6.dp else 14.dp
    val outerPadV = if (isTransparent) 4.dp else 12.dp
    val tierGap = if (isCompactHeight) 5.dp else 8.dp
    val goldAccent = if (palette.useLightText) Color(0xFFFDE047) else Color(0xFFB45309)
    val chipFill = if (isTransparent) {
        if (palette.useLightText) Color(0x480F172A) else Color(0x48FFFFFF)
    } else {
        palette.cardTileBackground
    }
    val allPeriods = data.morningPeriods + data.afternoonPeriods

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .then(rootBgModifier)
            .padding(horizontal = outerPadH, vertical = outerPadV),
        verticalAlignment = Alignment.Top
    ) {
        // ==================== TIER 1: HERO WEATHER + 3D ART + 2026 & DUAL TEAR-OFF + CAN CHI CAPSULE ====================
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .wrapContentHeight()
                .clickable(openTodayAction),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Weekday + Giant Temperature + Condition + Location + High/Low Glass Capsules
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = data.today.vietnameseWeekday.uppercase(),
                    style = TextStyle(
                        color = ColorProvider(goldAccent),
                        fontSize = data.sp(10.5f),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = data.weather?.let { "${it.currentTemp}°" } ?: "--°",
                    style = TextStyle(
                        color = ColorProvider(palette.primaryText),
                        fontSize = data.sp(if (isCompactHeight) 28f else 35f, minSp = 22f, maxSp = 42f),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = data.weatherDesc,
                    style = TextStyle(
                        color = ColorProvider(palette.secondaryText),
                        fontSize = data.sp(10.5f)
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_location),
                        contentDescription = null,
                        modifier = GlanceModifier.size(11.dp)
                    )
                    Spacer(modifier = GlanceModifier.width(3.dp))
                    Text(
                        text = data.weather?.locationName ?: "Hậu Lộc",
                        style = TextStyle(
                            color = ColorProvider(palette.secondaryText),
                            fontSize = data.sp(10f)
                        ),
                        maxLines = 1
                    )
                }
                if (!isCompactHeight) {
                    Spacer(modifier = GlanceModifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = GlanceModifier
                                .cornerRadius(999.dp)
                                .background(chipFill)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = data.weather?.let { "☀ ${it.todayHigh}°C" } ?: "☀ --°C",
                                style = TextStyle(
                                    color = ColorProvider(palette.primaryText),
                                    fontSize = data.sp(9.5f),
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Box(
                            modifier = GlanceModifier
                                .cornerRadius(999.dp)
                                .background(chipFill)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = data.weather?.let { "🌙 ${it.todayLow}°C" } ?: "🌙 --°C",
                                style = TextStyle(
                                    color = ColorProvider(palette.secondaryText),
                                    fontSize = data.sp(9.5f),
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Center: Volumetric 3D Sun & Cloud Graphic
            if (!isNarrow) {
                Image(
                    provider = ImageProvider(data.scenicWeatherIconRes),
                    contentDescription = data.weatherDesc,
                    modifier = GlanceModifier
                        .size(if (isCompactHeight) 54.dp else 68.dp)
                        .padding(horizontal = 2.dp)
                )
            }

            Spacer(modifier = GlanceModifier.width(4.dp))

            // Right: Artistic Year "2026" + Dual Tear-Off Cards + Two-Tone Lunar Capsule (Image 5 & 6)
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${data.today.year}",
                        style = TextStyle(
                            color = ColorProvider(palette.primaryText),
                            fontSize = data.sp(if (isCompactHeight) 19f else 23f, minSp = 15f, maxSp = 28f),
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(22.dp)
                            .cornerRadius(11.dp)
                            .clickable(actionRunCallback<RefreshScenicWidgetAction>()),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(
                                if (palette.useLightText) R.drawable.ic_widget_refresh_light
                                else R.drawable.ic_widget_refresh_dark
                            ),
                            contentDescription = "Làm mới widget",
                            modifier = GlanceModifier.size(14.dp)
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(3.dp))

                // Dual Tear-Off Mini Cards:
                // Left Card = Solar Month/Day (THG 12 / 01)
                // Right Card = Non-redundant 2-character value (TUẦN / 13, H.NAY / T3, or TIẾT / 03)
                // so it never duplicates the 23/10 Lunar capsule right below and never truncates!
                val cardBg = if (palette.useLightText) Color(0x881E293B) else Color(0xE6FFFFFF)
                val (rightHeader, rightValue) = when (data.rightCardMode) {
                    WidgetRightCardMode.SCHOOL_WEEK -> "TUẦN" to "%02d".format(data.weekNumber)
                    WidgetRightCardMode.WEEKDAY -> "H.NAY" to data.today.shortDayCode
                    WidgetRightCardMode.PERIOD_COUNT -> "SỐ TIẾT" to "%02d".format(allPeriods.size)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Solar Date Card
                    Column(
                        modifier = GlanceModifier
                            .width(47.dp)
                            .cornerRadius(8.dp)
                            .background(cardBg),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .background(Color(0xFFEF4444))
                                .padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "THG ${data.today.month}",
                                style = TextStyle(
                                    color = ColorProvider(Color.White),
                                    fontSize = data.sp(8.5f, minSp = 7.5f, maxSp = 10.5f),
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                ),
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "%02d".format(data.today.day),
                            style = TextStyle(
                                color = ColorProvider(palette.primaryText),
                                fontSize = data.sp(15.5f, minSp = 12.5f, maxSp = 20f),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.padding(vertical = 2.dp)
                        )
                    }

                    Spacer(modifier = GlanceModifier.width(5.dp))

                    // Secondary Tear-Off Card (School Week / Weekday / Period Count)
                    Column(
                        modifier = GlanceModifier
                            .width(47.dp)
                            .cornerRadius(8.dp)
                            .background(cardBg),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .background(Color(0xFFF59E0B))
                                .padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = rightHeader,
                                style = TextStyle(
                                    color = ColorProvider(Color(0xFF111827)),
                                    fontSize = data.sp(8.5f, minSp = 7.5f, maxSp = 10.5f),
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                ),
                                maxLines = 1
                            )
                        }
                        Text(
                            text = rightValue,
                            style = TextStyle(
                                color = ColorProvider(palette.primaryText),
                                fontSize = data.sp(15.5f, minSp = 12.5f, maxSp = 20f),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.padding(vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(4.dp))

                // Two-Tone Lunar Capsule from Image 6: [ 23/10 ÂL | Bính Ngọ ]
                val lunarShort = "${data.todayLunar.day}/${data.todayLunar.month}${if (data.todayLunar.isLeap) "N" else ""} ÂL"
                Row(
                    modifier = GlanceModifier
                        .cornerRadius(999.dp)
                        .background(if (palette.useLightText) Color(0x660F172A) else Color(0x260F172A))
                        .clickable(openCalendarAction)
                        .padding(horizontal = 3.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = " $lunarShort ",
                        style = TextStyle(
                            color = ColorProvider(palette.primaryText),
                            fontSize = data.sp(9f, minSp = 8f, maxSp = 11.5f),
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Box(
                        modifier = GlanceModifier
                            .cornerRadius(999.dp)
                            .background(if (palette.useLightText) Color(0xFFF8FAFC) else Color(0xFF1E293B))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = data.todayLunar.canChiYear,
                            style = TextStyle(
                                color = ColorProvider(if (palette.useLightText) Color(0xFF0F172A) else Color.White),
                                fontSize = data.sp(8.5f, minSp = 7.5f, maxSp = 11f),
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // ==================== TIER 2: CONFIGURABLE MIDDLE TIER (5-DAY FORECAST or 7-DAY WEEK STRIP) ====================
        if (middleTierVisible) {
            when (data.middleTierMode) {
                WidgetMiddleTierMode.FORECAST_5D -> {
                    val forecastDays = data.forecasts5Days.ifEmpty { data.forecasts4Days }
                    if (forecastDays.isNotEmpty()) {
                        Spacer(modifier = GlanceModifier.height(tierGap))
                        ScenicHairlineDivider(palette.dividerColor)
                        Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 4.dp else 6.dp))

                        val visibleForecasts = forecastDays.take(if (isNarrow) 4 else 5)
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .wrapContentHeight()
                                .clickable(openTodayAction),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            visibleForecasts.forEachIndexed { idx, fc ->
                                ScenicForecastColumn(
                                    index = idx,
                                    forecast = fc,
                                    data = data,
                                    goldAccent = goldAccent,
                                    palette = palette,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                            }
                        }
                    }
                }

                WidgetMiddleTierMode.WEEK_STRIP_7D -> {
                    Spacer(modifier = GlanceModifier.height(tierGap))
                    ScenicHairlineDivider(palette.dividerColor)
                    Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 4.dp else 6.dp))

                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                            .clickable(openCalendarAction),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        data.weekStrip.forEach { dayItem ->
                            ScenicWeekStripDayColumn(
                                item = dayItem,
                                data = data,
                                palette = palette,
                                modifier = GlanceModifier.defaultWeight()
                            )
                        }
                    }
                }

                WidgetMiddleTierMode.HIDDEN -> Unit
            }
        }

        // ==================== TIER 3: PERSONAL TIMETABLE (EVENT-PILL STYLE) + QUOTE ====================
        Spacer(modifier = GlanceModifier.height(tierGap))
        ScenicHairlineDivider(palette.dividerColor)
        Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 4.dp else 6.dp))

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .wrapContentHeight()
                .clickable(openTimetableAction)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val leftTitle = when {
                    !data.isLoggedIn -> "THỜI KHÓA BIỂU CÁ NHÂN"
                    data.isSundayPreview -> "LỊCH DẠY THỨ HAI · TUẦN ${data.weekNumber}"
                    else -> "TKB HÔM NAY · TUẦN ${data.weekNumber}"
                }
                Text(
                    text = leftTitle,
                    style = TextStyle(
                        color = ColorProvider(goldAccent),
                        fontSize = data.sp(9.5f),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )

                val liveBadge = data.liveStatusBadgeText()
                if (liveBadge != null) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = liveBadge.first,
                        style = TextStyle(
                            color = ColorProvider(liveBadge.second),
                            fontSize = data.sp(9.5f),
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        ),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(4.dp))

            when {
                !data.isLoggedIn -> {
                    Text(
                        text = "Chạm để đăng nhập xem lịch dạy cá nhân của bạn",
                        style = TextStyle(
                            color = ColorProvider(palette.secondaryText),
                            fontSize = data.sp(11f)
                        ),
                        maxLines = 2
                    )
                }

                allPeriods.isEmpty() -> {
                    Text(
                        text = if (data.isSundayPreview) {
                            "Thứ Hai tuần mới chưa có tiết dạy"
                        } else {
                            "Hôm nay không có tiết dạy."
                        },
                        style = TextStyle(
                            color = ColorProvider(palette.secondaryText),
                            fontSize = data.sp(10.5f)
                        ),
                        maxLines = 1
                    )
                }

                else -> {
                    val visiblePeriods = selectPrioritizedPeriods(allPeriods, maxPeriodRows)
                    visiblePeriods.forEachIndexed { idx, period ->
                        if (idx > 0) {
                            Spacer(modifier = GlanceModifier.height(4.dp))
                        }
                        ScenicTimetablePillRow(
                            data = data,
                            period = period,
                            palette = palette,
                            goldAccent = goldAccent,
                            isTransparent = isTransparent
                        )
                    }

                    val hiddenCount = (allPeriods.size - visiblePeriods.size).coerceAtLeast(0)
                    if (hiddenCount > 0) {
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        Text(
                            text = "+$hiddenCount tiết khác hôm nay • Chạm để xem đủ",
                            style = TextStyle(
                                color = ColorProvider(palette.secondaryText),
                                fontSize = data.sp(9f),
                                textAlign = TextAlign.End
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Optional Inspirational Quote footer matching Image 6
            if (isTall && data.showQuoteOnWidget) {
                Spacer(modifier = GlanceModifier.height(5.dp))
                Text(
                    text = "“ ${data.dailyQuote} ”",
                    style = TextStyle(
                        color = ColorProvider(palette.secondaryText),
                        fontSize = data.sp(9.5f, minSp = 8.5f, maxSp = 12f),
                        fontStyle = FontStyle.Italic,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ScenicWeekStripDayColumn(
    item: WeekStripDay,
    data: WidgetRenderData,
    palette: WidgetPalette,
    modifier: GlanceModifier = GlanceModifier
) {
    val isToday = item.isToday
    val isSun = item.solar.isSunday
    val dayHeaderColor = when {
        isToday -> Color.White
        isSun -> palette.sundayColor
        else -> palette.secondaryText
    }
    val solarNumColor = when {
        isToday -> Color.White
        isSun -> palette.sundayColor
        else -> palette.primaryText
    }
    val lunarNumColor = when {
        isToday -> Color(0xFFFFEDD5)
        item.lunar.isSpecialLunarDay -> palette.accentOrange
        else -> palette.secondaryText
    }

    val boxMod = if (isToday) {
        modifier
            .cornerRadius(12.dp)
            .background(Color(0xFFEA580C))
            .padding(vertical = 4.dp, horizontal = 2.dp)
    } else {
        modifier.padding(vertical = 4.dp, horizontal = 2.dp)
    }

    Column(
        modifier = boxMod,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = item.solar.shortDayCode,
            style = TextStyle(
                color = ColorProvider(dayHeaderColor),
                fontSize = data.sp(9f, minSp = 8f),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
        Text(
            text = "${item.solar.day}",
            style = TextStyle(
                color = ColorProvider(solarNumColor),
                fontSize = data.sp(13f, minSp = 11f, maxSp = 17f),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
        Text(
            text = item.lunar.formatCellLabel(),
            style = TextStyle(
                color = ColorProvider(lunarNumColor),
                fontSize = data.sp(8.5f, minSp = 7.5f),
                fontWeight = if (item.lunar.isSpecialLunarDay || isToday) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ScenicForecastColumn(
    index: Int,
    forecast: DailyForecast,
    data: WidgetRenderData,
    goldAccent: Color,
    palette: WidgetPalette,
    modifier: GlanceModifier = GlanceModifier
) {
    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (index == 0) "H.NAY" else forecast.date.forecastShortLabel.uppercase(),
            style = TextStyle(
                color = ColorProvider(if (index == 0) goldAccent else palette.secondaryText),
                fontSize = data.sp(9.5f, minSp = 8.5f),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Image(
            provider = ImageProvider(WeatherCodeMapper.scenic3dIconRes(forecast.weatherCode, isDay = true)),
            contentDescription = null,
            modifier = GlanceModifier.size(22.dp)
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = "↓ ${forecast.tempMin}°",
            style = TextStyle(
                color = ColorProvider(palette.secondaryText),
                fontSize = data.sp(9.5f, minSp = 8.5f),
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
        Text(
            text = "↑ ${forecast.tempMax}°",
            style = TextStyle(
                color = ColorProvider(palette.primaryText),
                fontSize = data.sp(10f, minSp = 8.5f),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ScenicTimetablePillRow(
    data: WidgetRenderData,
    period: ResolvedPeriod,
    palette: WidgetPalette,
    goldAccent: Color,
    isTransparent: Boolean
) {
    val isNow = period.liveStatus == PeriodLiveStatus.TEACHING_NOW
    val isNext = period.liveStatus == PeriodLiveStatus.NEXT_PERIOD
    val isPast = period.liveStatus == PeriodLiveStatus.PAST

    val pillBg = when {
        isNow -> Color(0xFF10B981) // Emerald green (live now, like 20-11 in Image 5)
        isNext -> Color(0xFFF59E0B) // Warm amber (next up)
        isPast -> if (palette.useLightText) Color(0x66475569) else Color(0xFF94A3B8)
        period.isAfternoon -> Color(0xFF7C3AED) // Violet (afternoon, like 24-11 in Image 5)
        else -> Color(0xFF2563EB) // Royal blue (morning, like 16/11 in Image 6)
    }

    val badgeLabel = when {
        isNow && period.isAfternoon -> "● C${period.period}"
        isNow -> "● T${period.period}"
        isPast && period.isAfternoon -> "✓ C${period.period}"
        isPast -> "✓ T${period.period}"
        period.isAfternoon -> "Chiều ${period.period}"
        else -> "Tiết ${period.period}"
    }

    val rowBgModifier = when {
        isNow -> GlanceModifier
            .cornerRadius(10.dp)
            .background(palette.liveNowBackground)
            .padding(horizontal = 6.dp, vertical = 3.dp)
        isNext -> GlanceModifier
            .cornerRadius(10.dp)
            .background(palette.nextPeriodBackground)
            .padding(horizontal = 6.dp, vertical = 3.dp)
        isTransparent -> GlanceModifier.padding(horizontal = 2.dp, vertical = 2.dp)
        else -> GlanceModifier
            .cornerRadius(10.dp)
            .background(palette.cardTileBackground)
            .padding(horizontal = 6.dp, vertical = 3.dp)
    }

    val roomPrefix = period.room?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
    val rightMetaText = when {
        isNow -> {
            val left = (period.endTime.totalMinutes - data.now.totalMinutes).coerceAtLeast(1)
            "${roomPrefix}còn ${left}p"
        }
        isNext -> {
            val until = (period.startTime.totalMinutes - data.now.totalMinutes).coerceAtLeast(1)
            if (until < 60) "${roomPrefix}sau ${until}p"
            else "$roomPrefix${period.startTime.formatHHmm()} - ${period.endTime.formatHHmm()}"
        }
        else -> "$roomPrefix${period.startTime.formatHHmm()} - ${period.endTime.formatHHmm()}"
    }

    val rightMetaColor = when {
        isNow -> palette.liveNowAccent
        isNext -> palette.nextPeriodAccent
        isPast -> palette.mutedPastText
        else -> palette.secondaryText
    }

    val titleColor = if (isPast) palette.mutedPastText else palette.primaryText
    val cls = TimetableCalculator.compactClassName(period.className)
    val noteMark = if (!data.noteFor(period).isNullOrBlank()) " ✎" else ""
    val titleText = if (data.showSubjectOnWidget) {
        "$cls · ${period.subjectName}$noteMark"
    } else {
        "Lớp $cls$noteMark"
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .then(rowBgModifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Color-coded pill badge matching Image 5 & 6 date tags (20-11, 14/11)
        Box(
            modifier = GlanceModifier
                .width(52.dp)
                .cornerRadius(7.dp)
                .background(pillBg)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badgeLabel,
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = data.sp(9.5f, minSp = 8.5f, maxSp = 12f),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
        }

        Spacer(modifier = GlanceModifier.width(6.dp))

        Text(
            text = "•",
            style = TextStyle(
                color = ColorProvider(goldAccent),
                fontSize = data.sp(11f, minSp = 9.5f),
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )

        Spacer(modifier = GlanceModifier.width(5.dp))

        Text(
            text = titleText,
            style = TextStyle(
                color = ColorProvider(titleColor),
                fontSize = data.sp(11f, minSp = 9.5f),
                fontWeight = if (isNow || isNext) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        Text(
            text = rightMetaText,
            style = TextStyle(
                color = ColorProvider(rightMetaColor),
                fontSize = data.sp(9.5f, minSp = 8.5f),
                fontWeight = if (isNow || isNext) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.End
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ScenicHairlineDivider(color: Color) {
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    ) {}
}

/**
 * Ensures teachers with busy schedules always see their current & upcoming periods first
 * instead of having them pushed off-screen by already-finished early periods.
 */
internal fun selectPrioritizedPeriods(
    allPeriods: List<ResolvedPeriod>,
    maxCount: Int
): List<ResolvedPeriod> {
    if (allPeriods.size <= maxCount) return allPeriods
    val firstActiveIdx = allPeriods.indexOfFirst {
        it.liveStatus == PeriodLiveStatus.TEACHING_NOW ||
            it.liveStatus == PeriodLiveStatus.NEXT_PERIOD ||
            it.liveStatus == PeriodLiveStatus.UPCOMING
    }
    if (firstActiveIdx <= 0) return allPeriods.take(maxCount)
    val startIdx = firstActiveIdx.coerceAtMost((allPeriods.size - maxCount).coerceAtLeast(0))
    return allPeriods.subList(startIdx, (startIdx + maxCount).coerceAtMost(allPeriods.size))
}
