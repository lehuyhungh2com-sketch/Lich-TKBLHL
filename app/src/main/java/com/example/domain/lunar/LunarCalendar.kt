package com.example.domain.lunar

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

data class LunarDate(
    val day: Int,
    val month: Int,
    val year: Int,
    val isLeap: Boolean,
    val julianDay: Int
) {
    val canChiYear: String
        get() = LunarCalendar.getYearCanChi(year)

    val canChiMonth: String
        get() = LunarCalendar.getMonthCanChi(year, month)

    val canChiDay: String
        get() = LunarCalendar.getDayCanChi(julianDay)

    /** e.g. "17/10 ÂL • Bính Ngọ" or "17/10N ÂL • Bính Ngọ" for leap month */
    fun formatBadge(): String {
        val leapSuffix = if (isLeap) "N" else ""
        return "$day/$month$leapSuffix ÂL • $canChiYear"
    }

    /** Short cell label for 7-day strip / month grid: "1/11" on day 1, otherwise "17" */
    fun formatCellLabel(): String {
        return if (day == 1) {
            val leapSuffix = if (isLeap) "N" else ""
            "1/$month$leapSuffix"
        } else {
            day.toString()
        }
    }

    val isSpecialLunarDay: Boolean
        get() = day == 1 || day == 15
}

/**
 * 100% offline Vietnamese Lunar Calendar engine based on Ho Ngoc Duc's astronomical algorithm
 * for Vietnam Standard Time (UTC+7).
 */
object LunarCalendar {

    private const val VN_TIMEZONE = 7.0

    private val THIEN_CAN = arrayOf(
        "Giáp", "Ất", "Bính", "Đinh", "Mậu",
        "Kỷ", "Canh", "Tân", "Nhâm", "Quý"
    )

    private val DIA_CHI = arrayOf(
        "Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ",
        "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi"
    )

    fun jdFromDate(dd: Int, mm: Int, yy: Int): Int {
        val a = (14 - mm) / 12
        val y = yy + 4800 - a
        val m = mm + 12 * a - 3
        var jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
        if (jd < 2299161) {
            jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - 32083
        }
        return jd
    }

    private fun newMoon(k: Int): Double {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val dr = PI / 180.0
        var jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * t2 - 0.000000155 * t3
        jd1 += 0.00033 * sin((166.56 + 132.87 * t - 0.009173 * t2) * dr)
        val m = 359.2242 + 29.10535608 * k - 0.0000333 * t2 - 0.00000347 * t3
        val mpr = 306.0253 + 385.81691806 * k + 0.0107306 * t2 + 0.00001236 * t3
        val f = 21.2964 + 390.67050646 * k - 0.0016528 * t2 - 0.00000239 * t3
        var c1 = (0.1734 - 0.000393 * t) * sin(m * dr) + 0.0021 * sin(2 * dr * m)
        c1 = c1 - 0.4068 * sin(mpr * dr) + 0.0161 * sin(dr * 2 * mpr)
        c1 -= 0.0004 * sin(dr * 3 * mpr)
        c1 = c1 + 0.0104 * sin(dr * 2 * f) - 0.0051 * sin(dr * (m + mpr))
        c1 = c1 - 0.0074 * sin(dr * (m - mpr)) + 0.0004 * sin(dr * (2 * f + m))
        c1 = c1 - 0.0004 * sin(dr * (2 * f - m)) - 0.0006 * sin(dr * (2 * f + mpr))
        c1 = c1 + 0.0010 * sin(dr * (2 * f - mpr)) + 0.0005 * sin(dr * (2 * mpr + m))
        val deltaT = if (t < -11.0) {
            0.001 + 0.000839 * t + 0.0002261 * t2 - 0.00000845 * t3 - 0.000000081 * t * t3
        } else {
            -0.000278 + 0.000265 * t + 0.000262 * t2
        }
        return jd1 + c1 - deltaT
    }

    private fun getNewMoonDay(k: Int, timeZone: Double): Int {
        return floor(newMoon(k) + 0.5 + timeZone / 24.0).toInt()
    }

    private fun sunLongitude(jdn: Double): Double {
        val t = (jdn - 2451545.0) / 36525.0
        val t2 = t * t
        val dr = PI / 180.0
        val m = 357.52910 + 35999.05030 * t - 0.0001559 * t2 - 0.00000048 * t * t2
        val l0 = 280.46645 + 36000.76983 * t + 0.0003032 * t2
        var dl = (1.914600 - 0.004817 * t - 0.000014 * t2) * sin(dr * m)
        dl += (0.019993 - 0.000101 * t) * sin(dr * 2 * m) + 0.000290 * sin(dr * 3 * m)
        var l = (l0 + dl) * dr
        l -= PI * 2 * floor(l / (PI * 2))
        return l
    }

    private fun getSunLongitude(dayNumber: Int, timeZone: Double): Int {
        return floor(sunLongitude(dayNumber - 0.5 - timeZone / 24.0) / PI * 6.0).toInt()
    }

    private fun getLunarMonth11(yy: Int, timeZone: Double): Int {
        val off = jdFromDate(31, 12, yy) - 2415021
        val k = floor(off / 29.530588853).toInt()
        var nm = getNewMoonDay(k, timeZone)
        val sunLong = getSunLongitude(nm, timeZone)
        if (sunLong >= 9) {
            nm = getNewMoonDay(k - 1, timeZone)
        }
        return nm
    }

    private fun getLeapMonthOffset(a11: Int, timeZone: Double): Int {
        val k = floor((a11 - 2415021.076998695) / 29.530588853 + 0.5).toInt()
        var last: Int
        var i = 1
        var arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone)
        do {
            last = arc
            i++
            arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone)
        } while (arc != last && i < 14)
        return i - 1
    }

    fun convertSolar2Lunar(date: VnDate): LunarDate {
        return convertSolar2Lunar(date.day, date.month, date.year, VN_TIMEZONE)
    }

    fun convertSolar2Lunar(
        dd: Int,
        mm: Int,
        yy: Int,
        timeZone: Double = VN_TIMEZONE
    ): LunarDate {
        val dayNumber = jdFromDate(dd, mm, yy)
        val k = floor((dayNumber - 2415021.076998695) / 29.530588853).toInt()
        var monthStart = getNewMoonDay(k + 1, timeZone)
        if (monthStart > dayNumber) {
            monthStart = getNewMoonDay(k, timeZone)
        }
        var a11 = getLunarMonth11(yy, timeZone)
        var b11 = a11
        val lunarYear: Int
        if (a11 >= monthStart) {
            lunarYear = yy
            a11 = getLunarMonth11(yy - 1, timeZone)
        } else {
            lunarYear = yy + 1
            b11 = getLunarMonth11(yy + 1, timeZone)
        }
        val lunarDay = dayNumber - monthStart + 1
        val diff = floor((monthStart - a11) / 29.0).toInt()
        var lunarLeap = false
        var lunarMonth = diff + 11
        if (b11 - a11 > 365) {
            val leapMonthDiff = getLeapMonthOffset(a11, timeZone)
            if (diff >= leapMonthDiff) {
                lunarMonth = diff + 10
                if (diff == leapMonthDiff) {
                    lunarLeap = true
                }
            }
        }
        if (lunarMonth > 12) {
            lunarMonth -= 12
        }
        if (lunarMonth >= 11 && diff < 4) {
            return LunarDate(lunarDay, lunarMonth, lunarYear - 1, lunarLeap, dayNumber)
        }
        return LunarDate(lunarDay, lunarMonth, lunarYear, lunarLeap, dayNumber)
    }

    fun getYearCanChi(lunarYear: Int): String {
        val can = THIEN_CAN[((lunarYear + 6) % 10 + 10) % 10]
        val chi = DIA_CHI[((lunarYear + 8) % 12 + 12) % 12]
        return "$can $chi"
    }

    fun getMonthCanChi(lunarYear: Int, lunarMonth: Int): String {
        val can = THIEN_CAN[((lunarYear * 12 + lunarMonth + 3) % 10 + 10) % 10]
        val chi = DIA_CHI[((lunarMonth + 1) % 12 + 12) % 12]
        return "$can $chi"
    }

    fun getDayCanChi(julianDay: Int): String {
        val can = THIEN_CAN[((julianDay + 9) % 10 + 10) % 10]
        val chi = DIA_CHI[((julianDay + 1) % 12 + 12) % 12]
        return "$can $chi"
    }

    fun getHourCanChi(julianDay: Int, hour: Int): String {
        val chiIndex = ((hour + 1) / 2) % 12
        val startCanIndex = (((julianDay - 1) * 2) % 10 + 10) % 10
        val can = THIEN_CAN[(startCanIndex + chiIndex) % 10]
        val chi = DIA_CHI[chiIndex]
        return "$can $chi"
    }

    fun getVietnameseHolidayLabel(solar: VnDate, lunar: LunarDate): String? {
        return when {
            lunar.month == 1 && lunar.day == 1 -> "Tết Nguyên Đán"
            lunar.month == 1 && lunar.day == 15 -> "Rằm tháng Giêng"
            lunar.month == 3 && lunar.day == 10 -> "Giỗ Tổ Hùng Vương"
            lunar.month == 4 && lunar.day == 15 -> "Lễ Phật Đản"
            lunar.month == 5 && lunar.day == 5 -> "Tết Đoan Ngọ"
            lunar.month == 7 && lunar.day == 15 -> "Lễ Vu Lan"
            lunar.month == 8 && lunar.day == 15 -> "Tết Trung Thu"
            lunar.month == 12 && lunar.day == 23 -> "Ông Công Ông Táo"
            solar.month == 1 && solar.day == 1 -> "Tết Dương Lịch"
            solar.month == 3 && solar.day == 8 -> "Quốc tế Phụ nữ 8/3"
            solar.month == 4 && solar.day == 30 -> "Giải phóng miền Nam"
            solar.month == 5 && solar.day == 1 -> "Quốc tế Lao động"
            solar.month == 9 && solar.day == 2 -> "Quốc khánh 2/9"
            solar.month == 9 && solar.day == 5 -> "Ngày Khai giảng năm học mới"
            solar.month == 10 && solar.day == 20 -> "Ngày Phụ nữ Việt Nam"
            solar.month == 11 && solar.day == 20 -> "Ngày Nhà giáo Việt Nam 20/11"
            solar.month == 12 && solar.day == 22 -> "Ngày Thành lập QĐND Việt Nam"
            else -> null
        }
    }

    /**
     * Returns the Vietnamese 24 Solar Term (Tiết khí) corresponding to the solar date.
     */
    fun getSolarTermName(date: VnDate): String {
        val m = date.month
        val d = date.day
        return when (m) {
            1 -> if (d < 20) "Tiểu Hàn" else "Đại Hàn"
            2 -> if (d < 19) "Lập Xuân" else "Vũ Thủy"
            3 -> if (d < 21) "Kinh Trập" else "Xuân Phân"
            4 -> if (d < 20) "Thanh Minh" else "Cốc Vũ"
            5 -> if (d < 21) "Lập Hạ" else "Tiểu Mãn"
            6 -> if (d < 21) "Mang Chủng" else "Hạ Chí"
            7 -> if (d < 23) "Tiểu Thử" else "Đại Thử"
            8 -> if (d < 23) "Lập Thu" else "Xử Thử"
            9 -> if (d < 23) "Bạch Lộ" else "Thu Phân"
            10 -> if (d < 23) "Hàn Lộ" else "Sương Giáng"
            11 -> if (d < 22) "Lập Đông" else "Tiểu Tuyết"
            else -> if (d < 22) "Đại Tuyết" else "Đông Chí"
        }
    }

    /**
     * Returns the 6 Auspicious Hours (Giờ Hoàng Đạo) for the given Julian day.
     */
    fun getAuspiciousHours(julianDay: Int): List<String> {
        val chiIndex = ((julianDay + 1) % 12 + 12) % 12
        return when (chiIndex % 6) {
            0 -> listOf("Tý (23-1h)", "Sửu (1-3h)", "Mão (5-7h)", "Ngọ (11-13h)", "Thân (15-17h)", "Dậu (17-19h)")
            1 -> listOf("Dần (3-5h)", "Mão (5-7h)", "Tỵ (9-11h)", "Thân (15-17h)", "Tuất (19-21h)", "Hợi (21-23h)")
            2 -> listOf("Tý (23-1h)", "Sửu (1-3h)", "Thìn (7-9h)", "Tỵ (9-11h)", "Mùi (13-15h)", "Tuất (19-21h)")
            3 -> listOf("Tý (23-1h)", "Dần (3-5h)", "Mão (5-7h)", "Ngọ (11-13h)", "Mùi (13-15h)", "Dậu (17-19h)")
            4 -> listOf("Dần (3-5h)", "Thìn (7-9h)", "Tỵ (9-11h)", "Thân (15-17h)", "Dậu (17-19h)", "Hợi (21-23h)")
            else -> listOf("Sửu (1-3h)", "Thìn (7-9h)", "Ngọ (11-13h)", "Mùi (13-15h)", "Tuất (19-21h)", "Hợi (21-23h)")
        }
    }

    /**
     * Finds the next [limit] Vietnamese holidays starting from [fromDate] within the next 180 days.
     * Returns triples of (SolarDate, HolidayName, DaysRemaining).
     */
    fun getUpcomingVietnameseHolidays(fromDate: VnDate, limit: Int = 4): List<Triple<VnDate, String, Int>> {
        val results = mutableListOf<Triple<VnDate, String, Int>>()
        for (offset in 0..180) {
            val candidate = fromDate.plusDays(offset)
            val lunar = convertSolar2Lunar(candidate)
            val label = getVietnameseHolidayLabel(candidate, lunar)
            if (label != null) {
                results.add(Triple(candidate, label, offset))
                if (results.size >= limit) break
            }
        }
        return results
    }
}
