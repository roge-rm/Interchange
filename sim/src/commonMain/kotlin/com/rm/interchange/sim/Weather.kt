package com.rm.interchange.sim

/**
 * A weather system crossing the map: a low bringing rain or snow, a storm, a
 * patch of summer showers, or a fog bank. Where it is and how far it moves a
 * day are in 256ths of a tile; the game moves it once a day and the screen
 * slides it on between.
 *
 * Ahead of a low the air is [warmth] warmer, behind it colder, so rain can
 * turn to snow as one goes over. A [freezing] one brings freezing rain where
 * it's just below zero.
 */
class Front(
    val kind: Int,
    var x: Int,
    var y: Int,
    val dx: Int,
    val dy: Int,
    /** In tiles. */
    val radius: Int,
    /** Precipitation under its middle, in hundredths of a mm a day. */
    val strength: Int,
    /** In tenths of a degree. */
    val warmth: Int,
    var life: Int,
    val freezing: Boolean,
) {
    fun copy() = Front(kind, x, y, dx, dy, radius, strength, warmth, life, freezing)

    /** How much of its strength reaches the middle of tile ([tx], [ty]), in 256ths, falling off to none at its edge. */
    fun reach(tx: Int, ty: Int): Int {
        val ex = (tx * 256L + 128 - x)
        val ey = (ty * 256L + 128 - y)
        val r = radius * 256L
        val d2 = ex * ex + ey * ey
        if (d2 >= r * r) return 0
        return (256 - d2 * 256 / (r * r)).toInt()
    }

    /** 1 if tile ([tx], [ty]) is ahead of it, the way it's going, else -1. */
    fun side(tx: Int, ty: Int): Int = if ((tx * 256L + 128 - x) * dx + (ty * 256L + 128 - y) * dy >= 0) 1 else -1

    companion object {
        const val LOW = 0
        const val STORM = 1
        const val SHOWERS = 2
        const val FOG = 3
    }
}

/**
 * The weather on every tile, kept as bytes: snow depth in cm; ice, as a glaze
 * in mm on land and as its thickness in cm on water; how wet the ground is,
 * in mm; and how deep the frost goes, in cm. Mud is where wet ground is
 * thawing or soaked.
 *
 * Also the fronts crossing the map, the air's warmth against the normals in
 * tenths ([anomaly]), and the wind at the middle of the map.
 */
class Weather(size: Int) {
    val snow = ByteArray(size)
    val ice = ByteArray(size)
    val wet = ByteArray(size)
    val frost = ByteArray(size)
    val fronts = ArrayList<Front>()
    var anomaly = 0
    /** The map's precipitation over the last month or so, in hundredths of a mm a day, to keep it near the normals. */
    var recent = -1
    /** Where the wind blows from, in eighths round from the west towards the north, and how hard, in km/h. */
    var windFrom = 0
    var wind = 0

    /** How far each water tile is from the shore, up to [FAR], worked out on first use. Not saved. */
    internal var shore: ByteArray? = null

    companion object {
        const val FAR = 12
        /** Snow on a track, in cm, that slows trains, and that stops them till they've pushed through. */
        const val DEEP = 25
        const val BLOCKING = 80
    }
}

/** The weather on one tile today, worked out from the fronts and the climate. */
class Sky(val temperature: Int, val precipitation: Int, val freezing: Boolean, val fog: Boolean) {
    val snowing get() = precipitation > 0 && temperature <= 0
}

/**
 * Today's air temperature, precipitation and fog on tile ([x], [y]) at height
 * [h] in steps, from the climate and [fronts], on a map [mapHeight] tall.
 * The game and the screen both use it, the screen with copies of the fronts.
 */
fun skyAt(region: Region, year: Int, doy: Int, anomaly: Int, fronts: List<Front>, mapHeight: Int, x: Int, y: Int, h: Int): Sky {
    var t = Climate.normal(region, year, doy) + anomaly
    t += (y - mapHeight / 2) * Climate.NORTH_SOUTH / mapHeight.coerceAtLeast(1)
    t -= (h - Climate.BASE_HEIGHT) * Climate.LAPSE
    var p = 0
    var freezingShare = 0
    var fog = false
    for (f in fronts) {
        val r = f.reach(x, y)
        if (r == 0) continue
        if (f.kind == Front.FOG) {
            if (r > 64) fog = true
            continue
        }
        t += f.warmth * f.side(x, y) * r / 256
        val add = f.falls(r, x, y)
        p += add
        if (f.freezing) freezingShare += add
    }
    p = wrung(p, h)
    return Sky(t, p, freezes(p, freezingShare, t), fog)
}

/** What front [this] drops on tile ([x], [y]) where [r] of its strength reaches. */
private fun Front.falls(r: Int, x: Int, y: Int): Int {
    val add = strength * r / 256
    // Showers fall in cells, some places soaked and others missed.
    return if (kind != Front.SHOWERS) add else if (cellDice(x / 3, y / 3, this.x xor this.y) < 100) add * 5 / 2 else 0
}

/** Precipitation [p] at height [h]: hills wring more out of the air. */
private fun wrung(p: Int, h: Int): Int = if (p > 0) p * (16 + h.coerceAtLeast(0)) / 16 else p

/** Whether precipitation [p], [share] of it from fronts with freezing rain, freezes where it lands at temperature [t]. */
private fun freezes(p: Int, share: Int, t: Int): Boolean = share * 2 > p && t in -40..5

/** A number from 0 to 255 for cell ([x], [y]) and [salt], the same every time. */
internal fun cellDice(x: Int, y: Int, salt: Int): Int {
    var h = x * 374761393 + y * 668265263 + salt * 1442695041
    h = (h xor (h ushr 13)) * 1274126177
    return (h xor (h ushr 16)) and 255
}

/** Rounds [hundredths] to whole units, up or down by [dice], a tile's [cellDice] for the day, so small daily amounts still add up. */
private fun ditherBy(hundredths: Int, dice: Int): Int {
    if (hundredths <= 0) return 0
    val whole = hundredths / 100
    return whole + if (dice * 100 / 256 < hundredths % 100) 1 else 0
}

/** The mean height of tile ([x], [y])'s corners, in steps. */
internal fun World.tileHeight(x: Int, y: Int): Int =
    (heightAt(x, y) + heightAt(x + 1, y) + heightAt(x + 1, y + 1) + heightAt(x, y + 1)) / 4

/** Today's weather on tile ([x], [y]). */
fun World.skyAt(x: Int, y: Int): Sky {
    val year = Calendar.year(startYear, day)
    return skyAt(settings.region, year, Calendar.dayOfYear(startYear, day), weather.anomaly, weather.fronts, height, x, y, tileHeight(x, y))
}

private fun u(b: Byte) = b.toInt() and 255

/** How muddy tile [i] is, 0 to 255: wet ground that's thawing out, or soaked. */
fun World.mud(i: Int): Int {
    val g = ground[i].toInt()
    if (g == Ground.ROCK || g == Ground.SNOW || u(weather.snow[i]) > 2) return 0
    val wet = u(weather.wet[i])
    val thawing = u(weather.frost[i]) in 1..60
    return when {
        thawing && wet > 30 -> minOf(255, wet * 3)
        wet > 90 -> minOf(255, (wet - 90) * 3)
        else -> 0
    }
}

/** Starts the weather off on a new map from the middle of October before the first day, so it opens with what snow and ice the winter has left. */
internal fun World.startWeather() {
    for (d in -WARM_UP_DAYS until settings.startDay) weatherDay(d)
}

/** The weather's day: the air, the fronts moved on and new ones, then every tile across the cores. */
internal fun World.weatherDay(today: Int = day) {
    if (!settings.weather) return
    val w = weather
    val region = settings.region
    val year = Calendar.year(startYear, today)
    val doy = Calendar.dayOfYear(startYear, today)
    val normal = Climate.normal(region, year, doy)
    val winter = normal < 0

    // The air: warm and cold spells come and go, and now and then a deep cold snap in winter.
    w.anomaly = w.anomaly * 7 / 8 + rng.below(61) - 30
    if (winter && rng.below(45) == 0) w.anomaly -= 80 + rng.below(80)
    if (!winter && rng.below(60) == 0) w.anomaly += 40 + rng.below(40)

    for (f in w.fronts) {
        f.x += f.dx
        f.y += f.dy
        f.life--
    }
    w.fronts.removeAll { frontGone(it) }

    // Keep the map's precipitation near the normals: sample it on a coarse grid and bring in another front when it's been dry.
    val target = Climate.precipitation(region, year, doy)
    var sampled = 0L
    val grid = 8
    for (gy in 0 until grid) for (gx in 0 until grid) {
        val x = width * (2 * gx + 1) / (2 * grid)
        val y = height * (2 * gy + 1) / (2 * grid)
        sampled += skyAt(region, year, doy, w.anomaly, w.fronts, height, x, y, Climate.BASE_HEIGHT).precipitation
    }
    val fallen = (sampled / (grid * grid)).toInt()
    w.recent = if (w.recent < 0) target else (w.recent * 29 + fallen) / 30
    if (w.recent < target) {
        val short = (target - w.recent) * 100 / target.coerceAtLeast(1)
        if (rng.below(100) < 50 + short) newFront(normal, winter, target)
        if (rng.below(100) < short) newFront(normal, winter, target)
    }
    if (rng.below(100) < fogChance(region, doy)) newFog()

    // The wind at the middle of the map: spread from calm to twice the region's mean, stronger round a storm. Westerly, from the south-east side ahead of a low and the north-west behind.
    val mx = width / 2
    val my = height / 2
    val mean = windMean(region)
    var wind = rng.below(2 * mean + 1)
    var from = prevailing()
    var most = 0
    for (f in w.fronts) {
        if (f.kind == Front.FOG) continue
        val r = f.reach(mx, my)
        wind += r * (if (f.kind == Front.STORM) 50 else 15) / 256
        if (r > most) {
            most = r
            from = if (f.side(mx, my) > 0) 5 + rng.below(5) - 2 else 1 + rng.below(3) - 1
        }
    }
    w.wind = wind
    w.windFrom = from and 7

    tileWeather(year, doy, today)
}

/** A wind with no front near: mostly from the west, south-west or north-west, sometimes any way. */
private fun World.prevailing(): Int = if (rng.below(100) < 65) (intArrayOf(0, 0, 1, 7))[rng.below(4)] else rng.below(8)

/** A new low, storm or patch of showers, by the season. */
private fun World.newFront(normal: Int, winter: Boolean, target: Int) {
    val side = maxOf(width, height)
    val showers = normal > 120 && rng.below(100) < 45
    if (showers) {
        // Summer thunderstorms pop up anywhere and drift a little.
        weather.fronts += Front(
            Front.SHOWERS, rng.below(width) * 256, rng.below(height) * 256, (rng.below(9) - 2) * 256, (rng.below(7) - 3) * 256,
            6 + rng.below(9) + side / 128, target * (6 + rng.below(10)), 0, 1 + rng.below(2), false,
        )
        return
    }
    val storm = rng.below(8) == 0
    val radius = 14 + rng.below(26) + side / 48
    val speed = 10 + rng.below(22)
    // Mostly in from the west, on the prevailing westerlies, now and then up from the south.
    val fromSouth = rng.below(6) == 0
    val x: Int
    val y: Int
    val dx: Int
    val dy: Int
    if (fromSouth) {
        x = rng.below(width) * 256; y = (height + radius) * 256; dx = (rng.below(9) - 2) * 256; dy = -speed * 256
    } else {
        x = (rng.below(width / 3 + radius) - radius) * 256; y = rng.below(height) * 256; dx = speed * 256; dy = (rng.below(13) - 6) * 256
    }
    val days = (side + 2 * radius) / speed + 2
    weather.fronts += Front(
        if (storm) Front.STORM else Front.LOW, x, y, dx, dy, radius,
        target * (3 + rng.below(7)) * (if (storm) 2 else 1), 15 + rng.below(40), days, winter && rng.below(4) == 0,
    )
}

/** Chances in 100 a day of a fog bank: the Maritimes' summer fogs, and spring and autumn mornings elsewhere. */
private fun fogChance(region: Region, doy: Int): Int {
    val spring = doy in 75..150
    val summer = doy in 151..243
    val autumn = doy in 244..320
    return when {
        region == Region.MARITIMES && (spring || summer) -> 30
        spring || autumn -> 10
        else -> 3
    }
}

/** A fog bank over some water, if a look round finds any. */
private fun World.newFog() {
    repeat(8) {
        val x = rng.below(width)
        val y = rng.below(height)
        if (isWater(x, y)) {
            weather.fronts += Front(Front.FOG, x * 256, y * 256, (rng.below(5) - 2) * 128, (rng.below(5) - 2) * 128, 8 + rng.below(14), 0, 0, 1 + rng.below(2), false)
            return
        }
    }
}

/** How far each water tile is from land, up to [Weather.FAR], spreading out from the shore a ring at a time. */
internal fun World.shoreDistances(): ByteArray {
    weather.shore?.let { return it }
    val far = ByteArray(width * height) { Weather.FAR.toByte() }
    val first = ArrayList<Int>()
    for (y in 0 until height) for (x in 0 until width) if (!isWater(x, y)) {
        far[index(x, y)] = 0
        first += index(x, y)
    }
    var ring = first.toIntArray()
    for (d in 1 until Weather.FAR) {
        val next = ArrayList<Int>()
        for (i in ring) {
            val x = i % width
            val y = i / width
            for ((nx, ny) in arrayOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) {
                if (!inside(nx, ny)) continue
                val n = index(nx, ny)
                if (far[n].toInt() > d) {
                    far[n] = d.toByte()
                    next += n
                }
            }
        }
        ring = next.toIntArray()
    }
    weather.shore = far
    return far
}

/** Forgets the distances from shore, after the land has changed. */
internal fun World.shoreChanged() {
    weather.shore = null
}

/**
 * Every tile's day: snow falls, settles and melts, faster on slopes facing
 * south; rain and melt soak in and drain; frost goes deeper in the cold,
 * slower under snow; freezing rain glazes; lakes and the sea freeze from the
 * shore out and thaw in spring. Towns and the province clear roads a few days after it
 * stops snowing, or roll the snow flat before motor plows. Each band of rows
 * writes only its own tiles.
 */
private fun World.tileWeather(year: Int, doy: Int, today: Int) {
    val w = weather
    val shore = shoreDistances()
    val region = settings.region
    val fronts = w.fronts.toList()
    val plows = year >= PLOW_YEAR
    val spring = doy in 50..140
    val salt = today * 31 + seedBits
    val cover = fenceCover()
    val wind = w.wind
    val priority = priorityRoad.isNotEmpty()
    // Looking a tile up in these makes an object of its number, so they're only asked when they hold something.
    val dug = canals.isNotEmpty() || locks.isNotEmpty()
    val roofed = sheds.isNotEmpty()
    // The day's part of [skyAt]'s temperature, the same for every tile. The rest of it is worked out in the loop, without a [Sky] for each tile.
    val air = Climate.normal(region, year, doy) + w.anomaly + Climate.BASE_HEIGHT * Climate.LAPSE
    val bands = Workers.threads * 4
    val slides = Array(bands) { ArrayList<Int>() }
    parallelBandsIndexed(height, bands) { band, from, until ->
        for (y in from until until) {
            // Only the fronts that reach this row; fog doesn't touch the ground.
            val near = fronts.filter { f -> f.kind != Front.FOG && kotlin.math.abs(y * 256L + 128 - f.y) < f.radius * 256L }
            val rowAir = air + (y - height / 2) * Climate.NORTH_SOUTH / height
            for (x in 0 until width) {
                val i = index(x, y)
                // Its corners' heights: the back two, then the front two.
                val at = corner(x, y)
                val c0 = corners[at].toInt()
                val c1 = corners[at + 1].toInt()
                val c2 = corners[at + width + 1].toInt()
                val c3 = corners[at + width + 2].toInt()
                val h = (c0 + c1 + c2 + c3) / 4
                val southward = c0 + c1 - c2 - c3
                var t = rowAir - h * Climate.LAPSE
                var p = 0
                var freezingShare = 0
                for (k in near.indices) {
                    val f = near[k]
                    val r = f.reach(x, y)
                    if (r == 0) continue
                    t += f.warmth * f.side(x, y) * r / 256
                    val add = f.falls(r, x, y)
                    p += add
                    if (f.freezing) freezingShare += add
                }
                p = wrung(p, h)
                val dice = cellDice(x, y, salt)
                var snow = u(w.snow[i])
                var ice = u(w.ice[i])
                var wet = u(w.wet[i])
                var frost = u(w.frost[i])
                // Canals and locks freeze as the lakes do.
                if ((c0 == 0 && c1 == 0 && c2 == 0 && c3 == 0) || (dug && (canals.contains(i) || locks.containsKey(i)))) {
                    val far = shore[i].toInt()
                    if (t < 0) {
                        // Thickening slows as it gets thicker, under snow and out from the shore.
                        val grow = -t * 30 / (ice + 3) * 10 / (10 + snow) * 3 / (3 + far)
                        ice = minOf(250, ice + ditherBy(minOf(grow, 400), dice))
                    } else if (ice > 0) {
                        ice = maxOf(0, ice - ditherBy(t * 15 + 100, dice))
                    }
                    snow = if (ice >= 5) {
                        var s = snow + (if (t <= 0) ditherBy(p, dice) else 0)
                        if (t > 0) s -= ditherBy(t * 15 + p / 2, dice)
                        s.coerceIn(0, 250)
                    } else 0
                    w.ice[i] = ice.toByte(); w.snow[i] = snow.toByte()
                    continue
                }
                val melted: Int
                if (t <= 0) {
                    // Colder snow is fluffier; wet snow near freezing lies thinner.
                    snow += ditherBy(if (t < -100) p * 3 / 2 else if (t > DRY_SNOW) p / 2 else p, dice)
                    // The spring sun melts it off slopes facing south a little even below zero.
                    melted = if (spring && t > -50 && southward > 0) minOf(snow, ditherBy(40, dice)) else 0
                } else {
                    var m = t * 13 + p / 2
                    if (southward > 0) m = m * 3 / 2 else if (southward < 0) m = m * 3 / 5
                    melted = minOf(snow, ditherBy(m, dice))
                }
                snow -= melted
                // It settles a little each day, wet snow faster.
                snow -= ditherBy(snow * (if (t > DRY_SNOW) 15 else 5), dice)
                if (t > 0) wet += ditherBy(p, dice)
                wet += melted * 3
                if (frost == 0) wet -= wet / 12
                if (t > 0) wet -= ditherBy(t * 3 + 50, dice)
                if (t < 0) {
                    frost += ditherBy(-t * 120 / (frost + 10) * 20 / (20 + snow), dice)
                } else if (frost > 0) {
                    frost -= ditherBy(t * 20 + 50, dice)
                }
                if (freezes(p, freezingShare, t)) ice += ditherBy(p, dice)
                else if (t in -60..-1 && wet > 80 && snow < 2) ice += 1
                if (t > 0) ice -= ditherBy(t * 10 + 200, dice) else ice -= ditherBy(30, dice)
                // Wind drifts dry snow onto open track, unless a snow fence or trees nearby catch it; wet snow near freezing doesn't drift.
                if (track[i].toInt() != 0 && wind >= DRIFT_WIND && t <= DRY_SNOW && !cover[i] && !sheltered(x, y)) {
                    if (p > 0) snow += ditherBy(p * (wind - DRIFT_WIND + 10) / 15, dice)
                    else if (wind >= BLOWING_WIND && snow < 40) snow += ditherBy((wind - BLOWING_WIND + 5) * 12, dice)
                }
                // Deep snow on steep high ground lets go in a thaw or under heavy snow.
                if (snow >= AVALANCHE_SNOW && h >= AVALANCHE_HEIGHT && !isFlat(x, y) && (t > 0 || p >= 1500) && cellDice(x, y, salt + 9) < 6) slides[band] += i
                // Roads cleared some days after the snow stops, or while it's still falling once it's deep, by plow, or rolled flat before.
                // Towns do their own and any left without an owner; the province does companies' roads, less often.
                if (road[i].toInt() != 0 && snow > 2 && (p == 0 || snow >= DEEP_ROAD_SNOW)) {
                    val owned = roadOwner[i].toInt() >= 0
                    val town = if (owned) null else towns.getOrNull(townOf[i].toInt())
                    val busy = if (owned) (if (priority && priorityRoadAt(i)) PRIORITY_PLOW else COUNTRY_PLOW) else if (town != null && town.population > 5000) 128 else 70
                    if (cellDice(x, y, salt + 7) < busy) snow = if (plows) 2 else snow * 2 / 3
                }
                if (roofed && sheds.contains(i)) snow = 0
                w.snow[i] = snow.coerceIn(0, 250).toByte()
                w.ice[i] = ice.coerceIn(0, 250).toByte()
                w.wet[i] = wet.coerceIn(0, 250).toByte()
                w.frost[i] = frost.coerceIn(0, 250).toByte()
            }
        }
    }
    for (b in 0 until bands) for (i in slides[b]) avalanche(i)
}

/** Snow sliding down from tile [i]: downhill a few tiles, burying what's there, track too, and breaking the trees. */
private fun World.avalanche(i: Int) {
    var x = i % width
    var y = i / width
    val moving = (weather.snow[i].toInt() and 255) / 2
    weather.snow[i] = ((weather.snow[i].toInt() and 255) - moving).toByte()
    var buried = false
    for (k in 0 until AVALANCHE_RUN) {
        // On to the lowest tile next door, if it's lower.
        // Heights as the four corners added up, so a half step lower counts.
        fun h4(tx: Int, ty: Int) = heightAt(tx, ty) + heightAt(tx + 1, ty) + heightAt(tx + 1, ty + 1) + heightAt(tx, ty + 1)
        var best = -1
        var bestH = h4(x, y)
        for ((dx, dy) in arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
            if (!inside(x + dx, y + dy)) continue
            val h = h4(x + dx, y + dy)
            if (h < bestH) { bestH = h; best = index(x + dx, y + dy) }
        }
        if (best < 0) break
        x = best % width
        y = best / width
        if (sheds.contains(best) || isWater(x, y)) break
        weather.snow[best] = minOf(250, (weather.snow[best].toInt() and 255) + moving).toByte()
        trees[best] = 0
        touched(x, y)
        if (track[best].toInt() != 0) buried = true
    }
    if (buried) tell(News.AVALANCHE, index(x, y))
}

/** Whether trees stand next to ([x], [y]) to break the wind. */
private fun World.sheltered(x: Int, y: Int): Boolean {
    for (dy in -1..1) for (dx in -1..1) if (inside(x + dx, y + dy) && Trees.count(trees[index(x + dx, y + dy)].toInt()) >= 2) return true
    return false
}

/** Which tiles a snow fence covers: within [FENCE_REACH] tiles of one. Worked out again when fences change. */
internal fun World.fenceCover(): BooleanArray {
    fenceCoverCache?.let { return it }
    val cover = BooleanArray(width * height)
    for (f in fences) {
        val fx = f % width
        val fy = f / width
        for (dy in -FENCE_REACH..FENCE_REACH) for (dx in -FENCE_REACH..FENCE_REACH) if (inside(fx + dx, fy + dy)) cover[index(fx + dx, fy + dy)] = true
    }
    fenceCoverCache = cover
    return cover
}

/** Puts up or takes down a snow fence on open land, or a snow shed over straight track. */
internal fun World.snowWorks(company: Company, c: Command.SnowWorks) {
    if (!inside(c.x, c.y)) return
    val i = index(c.x, c.y)
    if (c.shed) {
        val t = track[i].toInt()
        if (owner[i].toInt() != company.id || (t != Track.X && t != Track.Y) || stationTiles.containsKey(i) || depotTiles.containsKey(i) || spanHeads.containsKey(i)) return
        if (sheds.remove(i)) { shedYears.remove(i); touched(c.x, c.y); return }
        if (company.money < woodBuild(SHED_COST, Mix.SHED, i)) return
        spend(company, Books.CONSTRUCTION, woodBuild(SHED_COST, Mix.SHED, i))
        sheds += i
        shedYears[i] = Calendar.year(startYear, day)
        weather.snow[i] = 0
    } else {
        if (fences.remove(i)) { fenceCoverCache = null; touched(c.x, c.y); return }
        if (track[i].toInt() != 0 || isWater(c.x, c.y) || house[i].toInt() != 0 || industryOf[i].toInt() != 0 || road[i].toInt() != 0 ||
            owner[i].toInt() != -1 || stationBuildings.containsKey(i)) return
        if (company.money < woodBuild(FENCE_COST, Mix.FENCE, i)) return
        spend(company, Books.CONSTRUCTION, woodBuild(FENCE_COST, Mix.FENCE, i))
        fences += i
        fenceCoverCache = null
    }
    touched(c.x, c.y)
}

/** Wind, in km/h, that drifts falling snow onto track, and that blows lying snow about. */
const val DRIFT_WIND = 25
const val BLOWING_WIND = 35
/** Snow falling or lying at or below this heat, in tenths of a degree, is dry enough to drift. */
const val DRY_SNOW = -50
/** How far round a snow fence catches drifting snow, in tiles. */
const val FENCE_REACH = 3
/** Snow, in cm, and height, in steps, for an avalanche, and how far it runs, in tiles. */
const val AVALANCHE_SNOW = 120
const val AVALANCHE_HEIGHT = 10
const val AVALANCHE_RUN = 10
/** Dollars for a snow fence on a tile, and a snow shed over one. */
const val FENCE_COST = 300L
const val SHED_COST = 3_000L


/** Whether tile ([x], [y]) slopes down towards the south, the bottom of the map. */

/** How snow, ice and mud look on tile [i], in steps, for knowing when to draw a chunk again. */
fun World.weatherLook(i: Int): Int {
    val s = u(weather.snow[i])
    val snow = when {
        s == 0 -> 0
        s < 3 -> 1
        s < 10 -> 2
        s < 30 -> 3
        else -> 4
    }
    val ice = u(weather.ice[i])
    val frozen = if (isWater(i % width, i / width) || canals.contains(i)) (if (ice >= 5) 1 + minOf(ice / 20, 2) else 0) else (if (ice > 3) 1 else 0)
    val mud = mud(i).let { if (it > 120) 2 else if (it > 0) 1 else 0 }
    val f = fire[i].toInt() and 255
    val burnt = if (f in 1..FIRE_DAYS) 3 else if (f >= BURNT_FROM) 1 + (f - BURNT_FROM) * 2 / (BURNT - BURNT_FROM + 1) else 0
    val c = condition[i].toInt() and 255
    val worn = if (track[i].toInt() == 0) 0 else if (c < VERY_WORN) 2 else if (c < WORN) 1 else 0
    return snow or (frozen shl 3) or (mud shl 5) or (burnt shl 7) or (worn shl 9)
}

/** Notes each chunk with a tile whose snow, ice, mud, fire or wear has changed how it looks, for the renderer to draw it again. */
internal fun World.weatherLooks() {
    val side = width / World.BLOCK
    val changed = BooleanArray(chunkVersions.size)
    val looks = weatherLooks ?: ShortArray(width * height).also { weatherLooks = it }
    parallelBands(height / World.CHUNK) { from, until ->
        for (cy in from until until) for (y in cy * World.CHUNK until (cy + 1) * World.CHUNK) for (x in 0 until width) {
            val i = index(x, y)
            val look = weatherLook(i).toShort()
            if (looks[i] != look) {
                looks[i] = look
                changed[y / World.BLOCK * side + x / World.BLOCK] = true
            }
        }
    }
    for (c in changed.indices) if (changed[c]) weatherVersions[c]++
}

/** Days of weather run before a new game starts. */
const val WARM_UP_DAYS = 75
/** The year towns start plowing their streets. */
const val PLOW_YEAR = 1920
/** Chance out of 256 a day that a road away from towns is cleared, a bit less than a small town's. */
const val COUNTRY_PLOW = 64
