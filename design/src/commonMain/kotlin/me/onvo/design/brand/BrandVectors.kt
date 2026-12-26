package me.onvo.design.brand

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The drawings behind the brand composables, for painters and share pictures. */
object BrandVectors {
    /** The VO mark without the padding of the app icon. */
    val mark: ImageVector by lazy {
        ImageVector
            .Builder("OnvoMark", 76.3.dp, 40.1.dp, 76.3f, 40.1f)
            .addGroup(translationX = -11f, translationY = -29.6f)
            .addPath(nodes(MARK), PathFillType.EvenOdd, fill = SolidColor(Color.Black))
            .clearGroup()
            .build()
    }

    val wordmark: ImageVector by lazy {
        ImageVector
            .Builder("OnvoWordmark", 92.dp, 24.dp, 1853f, 483f)
            // The original counts from the bottom, in tenths.
            .addGroup(scaleX = 0.1f, scaleY = -0.1f, translationX = -74f, translationY = 741f)
            .addPath(nodes(WORDMARK), PathFillType.NonZero, fill = SolidColor(Color.Black))
            .clearGroup()
            .build()
    }

    val google: ImageVector by lazy {
        val builder = ImageVector.Builder("Google", 24.dp, 24.dp, 24f, 24f)
        for ((color, path) in GOOGLE) builder.addPath(nodes(path), fill = SolidColor(Color(color)))
        builder.build()
    }

    val apple: ImageVector by lazy { glyph("Apple", APPLE) }

    val x: ImageVector by lazy { glyph("X", SocialPaths.tw) }

    /** One path on a 24 by 24 grid. */
    internal fun glyph(
        name: String,
        path: String,
    ): ImageVector = ImageVector
        .Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(nodes(path), PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        .build()

    private fun nodes(path: String) = PathParser().parsePathString(path).toNodes()
}

private const val MARK =
    "M11 36H20L36.8 59.8L50.65 38.5A20 20 0 1 1 51.5 61.9L56.8 56.6A12.6 12.6 0 1 0 56.8 42.6L39.5 69H34Z M32 30h8v8h-8Z"

private const val WORDMARK =
    "M5567 7397 c4 -8 703 -1090 1552 -2405 l1545 -2392 423 0 423 0 -2 2403 -3 2402 -417 3 -418 2 -2 -1581 -3 -1582 -1065 " +
        "1581 -1065 1582 -488 0 c-403 0 -487 -2 -480 -13z M10505 7388 c-3 -13 -4 -1094 -3 -2403 l3 -2380 421 -3 420 -2 1545 " +
        "2392 c849 1315 1548 2397 1552 2405 7 11 -77 13 -480 13 l-488 0 -1065 -1582 -1065 -1581 -3 1581 -2 1582 -415 0 -415 0 " +
        "-5 -22z M2915 7379 c-918 -95 -1689 -688 -2022 -1554 -49 -127 -108 -367 -129 -520 -25 -189 -23 -487 5 -670 76 -508 297 " +
        "-953 651 -1319 385 -396 839 -627 1415 -718 126 -19 525 -17 665 5 330 51 625 158 906 328 528 319 927 855 1079 1453 55 " +
        "219 69 341 69 601 0 172 -4 260 -18 350 -161 1056 -984 1875 -2041 2031 -124 18 -459 26 -580 13z m390 -829 c209 -20 362 " +
        "-63 540 -151 159 -78 286 -170 420 -304 224 -224 369 -487 429 -777 57 -275 39 -579 -49 -845 -106 -319 -333 -609 -635 " +
        "-810 -409 -273 -968 -328 -1445 -142 -404 157 -768 539 -906 949 -63 190 -73 262 -73 515 0 199 3 243 22 328 70 316 195 " +
        "542 431 778 148 147 281 245 434 317 254 121 541 170 832 142z M16625 7379 c-917 -95 -1690 -689 -2022 -1554 -49 -127 " +
        "-108 -367 -129 -520 -25 -189 -23 -487 5 -670 76 -508 297 -953 651 -1319 385 -396 839 -627 1415 -718 126 -19 525 -17 " +
        "665 5 330 51 625 158 906 328 529 319 927 855 1079 1453 55 219 69 341 69 601 0 172 -4 260 -18 350 -161 1056 -984 1875 " +
        "-2041 2031 -124 18 -459 26 -580 13z m390 -829 c209 -20 362 -63 540 -151 159 -78 286 -170 420 -304 224 -224 369 -487 " +
        "429 -777 57 -275 39 -579 -49 -845 -106 -319 -333 -609 -635 -810 -409 -273 -968 -328 -1445 -142 -404 157 -768 539 -906 " +
        "949 -63 189 -73 262 -73 515 0 200 2 243 22 328 71 317 195 542 431 778 148 147 281 245 434 317 254 121 541 170 832 142z " +
        "M6080 3015 l0 -425 425 0 425 0 0 425 0 425 -425 0 -425 0 0 -425z"

private val GOOGLE =
    listOf(
        0xFF4285F4 to
            "M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 " +
            "3.28-4.74 3.28-8.09z",
        0xFF34A853 to
            "M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 " +
            "0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z",
        0xFFFBBC05 to
            "M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 " +
            "1.18 4.93l2.85-2.22.81-.62z",
        0xFFEA4335 to
            "M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 " +
            "2.84c.87-2.6 3.3-4.53 6.16-4.53z",
    )

private const val APPLE =
    "M12.152 6.896 c-.948 0-2.415-1.078-3.96-1.04-2.04.027-3.91 1.183-4.961 3.014-2.117 3.675-.546 9.103 1.519 12.09 1.013 " +
        "1.454 2.208 3.09 3.792 3.039 1.52-.065 2.09-.987 3.935-.987 1.831 0 2.35.987 3.96.948 1.637-.026 2.676-1.48 " +
        "3.676-2.948 1.156-1.688 1.636-3.325 1.662-3.415-.039-.013-3.182-1.221-3.22-4.857-.026-3.04 2.48-4.494 " +
        "2.597-4.559-1.429-2.09-3.623-2.324-4.39-2.376-2-.156-3.675 1.09-4.61 1.09 zM15.53 3.83 c.843-1.012 1.4-2.427 " +
        "1.245-3.83-1.207.052-2.662.805-3.532 1.818-.78.896-1.454 2.338-1.273 3.714 1.338.104 2.715-.688 3.559-1.701"
