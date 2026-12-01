package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.WidgetCornerStyle
import com.example.data.local.WidgetMiddleTierMode
import com.example.data.local.WidgetRightCardMode
import com.example.data.local.WidgetTextTheme
import com.example.data.remote.WeatherCodeMapper
import com.example.domain.lunar.LunarCalendar
import com.example.domain.lunar.VnDate
import com.example.domain.lunar.VnTime
import com.example.domain.model.DailyForecast
import com.example.domain.model.PeriodLiveStatus
import com.example.domain.model.ResolvedPeriod
import com.example.domain.model.TimetableCalculator
import com.example.domain.model.WeatherSnapshot
import com.example.widget.WidgetDataBuilder
import com.example.widget.selectPrioritizedPeriods

/**
 * Interactive live Compose preview for Widget 5 ("Lịch Nghệ Thuật 3D & TKB") shown in SettingsScreen.
 * Mirrors the exact 3-tier transparent wallpaper-blended layout of ScenicCalendarTimetableWidget
 * inspired by Images 5 & 6 over a deep twilight ocean backdrop.
 */
@Composable
fun LiveScenicWidgetPreviewCard(
    today: VnDate,
    now: VnTime,
    weather: WeatherSnapshot?,
    todayPeriods: List<ResolvedPeriod>,
    weekNumber: Int,
    transparentMode: Boolean,
    opacity: Float,
    textTheme: WidgetTextTheme,
    cornerStyle: WidgetCornerStyle,
    fontScale: Float,
    showSubject: Boolean,
    rightCardMode: WidgetRightCardMode = WidgetRightCardMode.SCHOOL_WEEK,
    middleTierMode: WidgetMiddleTierMode = WidgetMiddleTierMode.FORECAST_5D,
    showQuote: Boolean = true,
    isSundayPreview: Boolean = false
) {
    val context = LocalContext.current
    val palette = WidgetDataBuilder.resolvePalette(
        context = context,
        transparentMode = transparentMode,
        opacity = opacity,
        textTheme = textTheme
    )
    val lunar = LunarCalendar.convertSolar2Lunar(today)
    val isTransparent = palette.isFullyTransparent
    val weatherCode = weather?.weatherCode ?: 2
    val isDay = weather?.isDay ?: (now.hour in 6..17)
    val weatherDesc = weather?.let { WeatherCodeMapper.descriptionVietnamese(it.weatherCode) } ?: "Mây rải rác"
    val heroIconRes = WeatherCodeMapper.scenic3dIconRes(weatherCode, isDay = isDay)
    val dailyQuote = WidgetDataBuilder.dailyQuoteFor(today)

    fun wSp(base: Float, minSp: Float = 8.5f, maxSp: Float = 38f) =
        (base * fontScale).coerceIn(minSp, maxSp).sp

    val goldAccent = if (palette.useLightText) Color(0xFFFDE047) else Color(0xFFB45309)
    val chipFill = if (isTransparent) {
        if (palette.useLightText) Color(0x480F172A) else Color(0x48FFFFFF)
    } else {
        palette.cardTileBackground
    }

    val wallpaperBrush = if (palette.useLightText) {
        Brush.verticalGradient(
            listOf(Color(0xFF07162C), Color(0xFF0F2D4E), Color(0xFF091B30))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFFBFDDF6), Color(0xFFE0F2FE), Color(0xFFFEF3C7))
        )
    }

    val previewForecasts: List<DailyForecast> = weather?.dailyForecasts?.take(5).orEmpty().ifEmpty {
        (0..4).map { idx ->
            DailyForecast(
                date = today.plusDays(idx),
                weatherCode = if (idx == 1) 0 else if (idx == 4) 61 else 2,
                tempMax = 30 - (idx % 2),
                tempMin = 22 + (idx % 2),
                precipitationProbability = if (idx == 4) 65 else 15
            )
        }
    }

    val (rightHeader, rightValue) = when (rightCardMode) {
        WidgetRightCardMode.SCHOOL_WEEK -> "TUẦN" to "%02d".format(weekNumber)
        WidgetRightCardMode.WEEKDAY -> "H.NAY" to today.shortDayCode
        WidgetRightCardMode.PERIOD_COUNT -> "SỐ TIẾT" to "%02d".format(todayPeriods.size)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(wallpaperBrush)
            .padding(10.dp)
            .testTag("scenic_widget_live_preview")
    ) {
        Surface(
            shape = RoundedCornerShape(cornerStyle.radiusDp.dp),
            color = palette.backgroundColor,
            border = if (isTransparent) null else BorderStroke(
                width = 1.dp,
                color = if (palette.useLightText) Color(0x33FFFFFF) else Color(0x22000000)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isTransparent) 6.dp else 12.dp, vertical = 8.dp)
            ) {
                // TIER 1: Hero Weather + 3D Icon + 2026 & Tear-off Cards + Dual-Tone Lunar Capsule
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = today.vietnameseWeekday.uppercase(),
                            color = goldAccent,
                            fontSize = wSp(10.5f),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = weather?.let { "${it.currentTemp}°" } ?: "28°",
                            color = palette.primaryText,
                            fontSize = wSp(32f, minSp = 22f, maxSp = 38f),
                            fontWeight = FontWeight.Bold,
                            lineHeight = wSp(34f, minSp = 24f, maxSp = 40f),
                            maxLines = 1
                        )
                        Text(
                            text = weatherDesc,
                            color = palette.secondaryText,
                            fontSize = wSp(10.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = palette.accentOrange,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = weather?.locationName ?: "Hậu Lộc",
                                color = palette.secondaryText,
                                fontSize = wSp(10f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(chipFill)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = weather?.let { "☀ ${it.todayHigh}°C" } ?: "☀ 31°C",
                                    color = palette.primaryText,
                                    fontSize = wSp(9.5f),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(chipFill)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = weather?.let { "🌙 ${it.todayLow}°C" } ?: "🌙 23°C",
                                    color = palette.secondaryText,
                                    fontSize = wSp(9.5f),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Image(
                        painter = painterResource(id = heroIconRes),
                        contentDescription = weatherDesc,
                        modifier = Modifier
                            .size(62.dp)
                            .padding(horizontal = 2.dp)
                    )

                    Spacer(modifier = Modifier.width(4.dp))

                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${today.year}",
                                color = palette.primaryText,
                                fontSize = wSp(21f, minSp = 16f, maxSp = 26f),
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        val cardBg = if (palette.useLightText) Color(0x881E293B) else Color(0xE6FFFFFF)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            // Solar tear-off card
                            Column(
                                modifier = Modifier
                                    .width(47.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(cardBg),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFFEF4444))
                                        .padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "THG ${today.month}",
                                        color = Color.White,
                                        fontSize = wSp(8.5f, minSp = 7.5f, maxSp = 10.5f),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "%02d".format(today.day),
                                    color = palette.primaryText,
                                    fontSize = wSp(15f, minSp = 13f, maxSp = 20f),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }

                            // Non-redundant secondary tear-off card (School Week / Weekday / Period Count)
                            Column(
                                modifier = Modifier
                                    .width(47.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(cardBg),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFFF59E0B))
                                        .padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = rightHeader,
                                        color = Color(0xFF111827),
                                        fontSize = wSp(8.5f, minSp = 7.5f, maxSp = 10.5f),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = rightValue,
                                    color = palette.primaryText,
                                    fontSize = wSp(15f, minSp = 13f, maxSp = 20f),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        // Two-Tone Lunar Capsule from Image 6: [ 23/10 ÂL | Bính Ngọ ]
                        val lunarShort = "${lunar.day}/${lunar.month}${if (lunar.isLeap) "N" else ""} ÂL"
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (palette.useLightText) Color(0x660F172A) else Color(0x260F172A))
                                .padding(horizontal = 3.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = " $lunarShort ",
                                color = palette.primaryText,
                                fontSize = wSp(9f, minSp = 8f, maxSp = 11.5f),
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (palette.useLightText) Color(0xFFF8FAFC) else Color(0xFF1E293B))
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lunar.canChiYear,
                                    color = if (palette.useLightText) Color(0xFF0F172A) else Color.White,
                                    fontSize = wSp(8.5f, minSp = 7.5f, maxSp = 11f),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // TIER 2: Configurable Middle Tier (5-Day Forecast, 7-Day Week Strip, or Hidden)
                when (middleTierMode) {
                    WidgetMiddleTierMode.FORECAST_5D -> {
                        Spacer(modifier = Modifier.height(7.dp))
                        HorizontalDivider(color = palette.dividerColor)
                        Spacer(modifier = Modifier.height(5.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            previewForecasts.forEachIndexed { idx, fc ->
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (idx == 0) "H.NAY" else fc.date.forecastShortLabel.uppercase(),
                                        color = if (idx == 0) goldAccent else palette.secondaryText,
                                        fontSize = wSp(9.5f, minSp = 8.5f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Image(
                                        painter = painterResource(id = WeatherCodeMapper.scenic3dIconRes(fc.weatherCode, isDay = true)),
                                        contentDescription = null,
                                        modifier = Modifier.size(21.dp)
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "↓ ${fc.tempMin}°",
                                        color = palette.secondaryText,
                                        fontSize = wSp(9.5f, minSp = 8.5f),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "↑ ${fc.tempMax}°",
                                        color = palette.primaryText,
                                        fontSize = wSp(10f, minSp = 8.5f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    WidgetMiddleTierMode.WEEK_STRIP_7D -> {
                        Spacer(modifier = Modifier.height(7.dp))
                        HorizontalDivider(color = palette.dividerColor)
                        Spacer(modifier = Modifier.height(5.dp))

                        val weekDays = today.weekDatesMondayToSunday()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            weekDays.forEach { d ->
                                val isTodayCell = d == today
                                val isSun = d.isSunday
                                val dLunar = LunarCalendar.convertSolar2Lunar(d)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isTodayCell) Color(0xFFEA580C) else Color.Transparent)
                                        .padding(vertical = 3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = d.shortDayCode,
                                        color = when {
                                            isTodayCell -> Color.White
                                            isSun -> palette.sundayColor
                                            else -> palette.secondaryText
                                        },
                                        fontSize = wSp(9f, minSp = 8f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "${d.day}",
                                        color = when {
                                            isTodayCell -> Color.White
                                            isSun -> palette.sundayColor
                                            else -> palette.primaryText
                                        },
                                        fontSize = wSp(12.5f, minSp = 10.5f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = dLunar.formatCellLabel(),
                                        color = when {
                                            isTodayCell -> Color(0xFFFFEDD5)
                                            dLunar.isSpecialLunarDay -> palette.accentOrange
                                            else -> palette.secondaryText
                                        },
                                        fontSize = wSp(8.5f, minSp = 7.5f),
                                        fontWeight = if (dLunar.isSpecialLunarDay || isTodayCell) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    WidgetMiddleTierMode.HIDDEN -> Unit
                }

                // TIER 3: Personal Timetable (Image 5 & 6 Event-Pill Style) + Optional Quote
                Spacer(modifier = Modifier.height(7.dp))
                HorizontalDivider(color = palette.dividerColor)
                Spacer(modifier = Modifier.height(5.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSundayPreview) "LỊCH DẠY THỨ HAI · TUẦN $weekNumber"
                        else "TKB HÔM NAY · TUẦN $weekNumber",
                        color = goldAccent,
                        fontSize = wSp(9.5f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (showQuote) {
                        Text(
                            text = "“ $dailyQuote ”",
                            color = palette.secondaryText,
                            fontSize = wSp(8.5f, minSp = 8f, maxSp = 10.5f),
                            fontStyle = FontStyle.Italic,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    } else {
                        Text(
                            text = if (todayPeriods.isEmpty()) "Không có tiết" else "${todayPeriods.size} tiết",
                            color = palette.secondaryText,
                            fontSize = wSp(9.5f),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                if (todayPeriods.isEmpty()) {
                    Text(
                        text = if (isSundayPreview) "Thứ Hai tuần mới chưa có tiết dạy" else "Hôm nay không có tiết dạy.",
                        color = palette.secondaryText,
                        fontSize = wSp(10.5f)
                    )
                } else {
                    val maxVisible = if (middleTierMode == WidgetMiddleTierMode.HIDDEN) 4 else 3
                    val visible = selectPrioritizedPeriods(todayPeriods, maxVisible)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        visible.forEach { period ->
                            val isNow = period.liveStatus == PeriodLiveStatus.TEACHING_NOW
                            val isNext = period.liveStatus == PeriodLiveStatus.NEXT_PERIOD
                            val isPast = period.liveStatus == PeriodLiveStatus.PAST
                            val pillColor = when {
                                isNow -> Color(0xFF10B981)
                                isNext -> Color(0xFFF59E0B)
                                isPast -> if (palette.useLightText) Color(0x66475569) else Color(0xFF94A3B8)
                                period.isAfternoon -> Color(0xFF7C3AED)
                                else -> Color(0xFF2563EB)
                            }
                            val badgeText = when {
                                isNow && period.isAfternoon -> "● C${period.period}"
                                isNow -> "● T${period.period}"
                                isPast && period.isAfternoon -> "✓ C${period.period}"
                                isPast -> "✓ T${period.period}"
                                period.isAfternoon -> "Chiều ${period.period}"
                                else -> "Tiết ${period.period}"
                            }
                            val rowBg = when {
                                isNow -> palette.liveNowBackground
                                isNext -> palette.nextPeriodBackground
                                isTransparent -> Color.Transparent
                                else -> palette.cardTileBackground
                            }
                            val cls = TimetableCalculator.compactClassName(period.className)
                            val title = if (showSubject) "$cls · ${period.subjectName}" else "Lớp $cls"
                            val roomPrefix = period.room?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                            val rightTime = "$roomPrefix${period.startTime.formatHHmm()} - ${period.endTime.formatHHmm()}"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(rowBg)
                                    .padding(
                                        horizontal = if (isTransparent && !isNow && !isNext) 2.dp else 6.dp,
                                        vertical = 3.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(52.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(pillColor)
                                        .padding(horizontal = 4.dp, vertical = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = badgeText,
                                        color = Color.White,
                                        fontSize = wSp(9.5f, minSp = 8.5f, maxSp = 12f),
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "•",
                                    color = goldAccent,
                                    fontSize = wSp(11f, minSp = 9.5f),
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = title,
                                    color = if (isPast) palette.mutedPastText else palette.primaryText,
                                    fontSize = wSp(11f, minSp = 9.5f),
                                    fontWeight = if (isNow || isNext) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = rightTime,
                                    color = if (isNow) palette.liveNowAccent else if (isNext) palette.nextPeriodAccent else palette.secondaryText,
                                    fontSize = wSp(9.5f, minSp = 8.5f),
                                    fontWeight = if (isNow || isNext) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
