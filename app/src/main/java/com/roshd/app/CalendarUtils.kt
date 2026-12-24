package com.roshd.app

import java.util.Calendar

object CalendarUtils {

    data class DateParts(
        val year: Int,
        val month: Int,
        val day: Int
    )

    fun fromGregorian(
        year: Int,
        month: Int,
        day: Int,
        language: Int
    ): DateParts = when (language) {
        1 -> gregorianToHijri(year, month, day)
        2 -> DateParts(year, month, day)
        else -> gregorianToJalali(year, month, day)
    }

    fun toGregorian(
        year: Int,
        month: Int,
        day: Int,
        language: Int
    ): DateParts = when (language) {
        1 -> hijriToGregorian(year, month, day)
        2 -> DateParts(year, month, day)
        else -> jalaliToGregorian(year, month, day)
    }

    fun display(dateKey: String, language: Int): String {
        val p = dateKey.split("-").mapNotNull { it.toIntOrNull() }

        if (p.size != 3) return dateKey

        val d = fromGregorian(
            p[0],
            p[1],
            p[2],
            language
        )

        val months = when (language) {
            1 -> listOf(
                "محرم", "صفر", "ربيع الأول", "ربيع الثاني",
                "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
                "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
            )

            2 -> listOf(
                "January", "February", "March", "April",
                "May", "June", "July", "August",
                "September", "October", "November", "December"
            )

            else -> listOf(
                "فروردین", "اردیبهشت", "خرداد", "تیر",
                "مرداد", "شهریور", "مهر", "آبان",
                "آذر", "دی", "بهمن", "اسفند"
            )
        }

        val number =
            if (language == 0) toFaDigits(d.day)
            else d.day.toString()

        val year =
            if (language == 0) toFaDigits(d.year)
            else d.year.toString()

        return "$number ${months[(d.month - 1).coerceIn(0, 11)]} $year"
    }

    fun currentParts(language: Int): DateParts {
        val c = Calendar.getInstance()

        return fromGregorian(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH),
            language
        )
    }

    fun toFaDigits(value: Int): String =
        value.toString().map { ch ->
            if (ch in '0'..'9') {
                ('۰'.code + ch.code - '0'.code).toChar()
            } else {
                ch
            }
        }.joinToString("")

    private fun gregorianToJdn(
        y0: Int,
        m0: Int,
        d: Int
    ): Int {
        val a = (14 - m0) / 12
        val y = y0 + 4800 - a
        val m = m0 + 12 * a - 3

        return d +
            (153 * m + 2) / 5 +
            365 * y +
            y / 4 -
            y / 100 +
            y / 400 -
            32045
    }

    private fun jdnToGregorian(jdn: Int): DateParts {
        val a = jdn + 32044
        val b = (4 * a + 3) / 146097
        val c = a - (146097 * b) / 4
        val d = (4 * c + 3) / 1461
        val e = c - (1461 * d) / 4
        val m = (5 * e + 2) / 153

        return DateParts(
            100 * b + d - 4800 + m / 10,
            m + 3 - 12 * (m / 10),
            e - (153 * m + 2) / 5 + 1
        )
    }

    private fun gregorianToJalali(
        gy0: Int,
        gm: Int,
        gd: Int
    ): DateParts {

        val gy = gy0 - 1600
        val gm0 = gm - 1
        val gd0 = gd - 1

        var gDayNo =
            365 * gy +
                (gy + 3) / 4 -
                (gy + 99) / 100 +
                (gy + 399) / 400

        val gdm = intArrayOf(
            31,
            if (isGregorianLeap(gy0)) 29 else 28,
            31, 30, 31, 30,
            31, 31, 30, 31, 30, 31
        )

        for (i in 0 until gm0) {
            gDayNo += gdm[i]
        }

        gDayNo += gd0

        var jDayNo = gDayNo - 79
        val jNp = jDayNo / 12053
        jDayNo %= 12053

        var jy = 979 + 33 * jNp + 4 * (jDayNo / 1461)

        jDayNo %= 1461

        if (jDayNo >= 366) {
            jy += (jDayNo - 1) / 365
            jDayNo = (jDayNo - 1) % 365
        }

        val jm: Int
        val jd: Int

        if (jDayNo < 186) {
            jm = 1 + jDayNo / 31
            jd = 1 + jDayNo % 31
        } else {
            jm = 7 + (jDayNo - 186) / 30
            jd = 1 + (jDayNo - 186) % 30
        }

        return DateParts(jy, jm, jd)
    }

    private fun jalaliToGregorian(
        jy0: Int,
        jm: Int,
        jd: Int
    ): DateParts {

        var jy = jy0 + 1595

        var days =
            -355668 +
                365 * jy +
                (jy / 33) * 8 +
                ((jy % 33 + 3) / 4)

        days += if (jm < 7) {
            (jm - 1) * 31
        } else {
            (jm - 7) * 30 + 186
        }

        days += jd

        var gy = 400 * (days / 146097)
        days %= 146097

        if (days > 36524) {
            gy += 100 * ((days - 1) / 36524)
            days = (days - 1) % 36524

            if (days >= 365) days++
        }

        gy += 4 * (days / 1461)
        days %= 1461

        if (days > 365) {
            gy += (days - 1) / 365
            days = (days - 1) % 365
        }

        val gd = days + 1

        val leap =
            gy % 4 == 0 &&
                (gy % 100 != 0 || gy % 400 == 0)

        val monthDays = intArrayOf(
            0, 31, if (leap) 29 else 28,
            31, 30, 31, 30, 31,
            31, 30, 31, 30, 31
        )

        var remaining = gd
        var gm = 1

        while (gm <= 12 && remaining > monthDays[gm]) {
            remaining -= monthDays[gm]
            gm++
        }

        return DateParts(
            gy,
            gm.coerceAtMost(12),
            remaining
        )
    }

    private fun gregorianToHijri(
        y: Int,
        m: Int,
        d: Int
    ): DateParts {

        val jd = gregorianToJdn(y, m, d)

        var year = (
            (30.0 * (jd - 1948439) + 10646.0) / 10631.0
        ).toInt().coerceAtLeast(1)

        while (islamicToJdn(year + 1, 1, 1) <= jd) year++
        while (islamicToJdn(year, 1, 1) > jd) year--

        val month = (12 downTo 1)
            .firstOrNull {
                islamicToJdn(year, it, 1) <= jd
            } ?: 1

        val day = jd - islamicToJdn(year, month, 1) + 1

        return DateParts(
            year,
            month,
            day.coerceIn(1, 30)
        )
    }

    private fun hijriToGregorian(
        y: Int,
        m: Int,
        d: Int
    ): DateParts =
        jdnToGregorian(islamicToJdn(y, m, d))

    private fun islamicToJdn(
        y: Int,
        m: Int,
        d: Int
    ): Int =
        d +
            kotlin.math.ceil(29.5 * (m - 1)).toInt() +
            (y - 1) * 354 +
            (3 + 11 * y) / 30 +
            1948439

    private fun isGregorianLeap(y: Int): Boolean =
        y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)
}
