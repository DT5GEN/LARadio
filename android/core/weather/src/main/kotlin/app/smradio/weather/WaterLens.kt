package app.smradio.weather

/**
 * How a drop on the glass is seen: it lies on the screen and works as a magnifying glass. All the water is one map
 * ([dropShader] puts a drop on it, the drops add up, so near ones flow together smoothly), and [lensShader] bends the
 * picture of the screen by it. A pixel of the map: red and green — the way from the middle of the drop, blue — its
 * size, alpha — the depth, all but the last multiplied by the depth. Everything is in the axes of the screen: the lamp
 * is above at the left however the phone is held.
 */
object WaterLens {
    /** the biggest drop of the map, dp */
    const val R_MAX = 16f

    /** the water of the map goes further than its edge is seen, in radii: there two drops reach for each other */
    const val SPREAD = 1.35f
    private const val DEEP = 0.5f

    /** the depth at which water is seen */
    val EDGE = depth(1f)

    /** empty rows between the screen and the map under it, or the edge of one shines into the other */
    const val GAP = 4

    private const val ZOOM = 1.5f
    private const val RIM = 0.9f
    private const val RIM_FROM = 0.55f

    /** what the mist adds to the screen by its own light and by the light of the room */
    private const val HAZE_LIGHT = 0.45f
    private const val HAZE_ROOM = 0.055f

    /** the depth of a drop alone at [q] radii from its middle */
    fun depth(q: Float) = (DEEP * (1 - q * q / (SPREAD * SPREAD))).coerceAtLeast(0f)

    /** what is seen in a drop at [q] radii from its middle lies at so many radii under it */
    fun source(q: Float): Float {
        val t = ((q - RIM_FROM) / (1 - RIM_FROM)).coerceIn(0f, 1f)
        return q / ZOOM + t * t * (3 - 2 * t) * RIM
    }

    /**
     * A drop on the map (AGSL). `at`, `r` in pixels of the map; `size` = radius in dp / [R_MAX]; `way`: where it runs,
     * `tall` times longer that way and narrower behind; `shape`: how its outline is uneven.
     */
    val dropShader = """
        uniform float2 at;
        uniform float r;
        uniform float size;
        uniform float2 way;
        uniform float tall;
        uniform float shape;
        half4 main(float2 p) {
            float2 v = p - at;
            float a = atan(v.y, v.x + 0.0001);
            float e = r * (1.0 + 0.055 * sin(2.0 * a + shape * 6.28) + 0.035 * sin(3.0 * a + shape * 17.0));
            float2 side = float2(-way.y, way.x);
            float along = dot(v, way) / tall;
            float across = dot(v, side) * (1.0 + 0.9 * (tall - 1.0) * clamp(-along / r, 0.0, 1.0));
            float2 u = (way * along + side * across) / e;
            float w = max(0.0, 1.0 - dot(u, u) / ${SPREAD * SPREAD}) * $DEEP;
            return half4(half2(clamp(u / ${2 * SPREAD} + 0.5, 0.0, 1.0) * w), half(size * w), half(w));
        }
    """

    /**
     * The water over the screen (AGSL): `content` is the screen and, [GAP] rows under it, the map; `size` of the screen
     * in pixels, `px` in a dp, `cell`: pixels of the map in a pixel of the screen,
     * `haze`: how much of the mist ([Mist.strength]) there is around. Where there is no water it is clear.
     */
    val lensShader = """
        uniform shader content;
        uniform float2 size;
        uniform float px;
        uniform float cell;
        uniform float haze;

        float4 map(float2 m) { return float4(content.eval(float2(m.x, m.y + size.y + $GAP.0))); }
        float3 seen(float2 p) { return float3(content.eval(clamp(p, float2(0.5), size - float2(0.5))).rgb); }
        float ease(float a, float b, float v) { float t = clamp((v - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }

        half4 main(float2 p) {
            if (p.y >= size.y) return half4(0.0);
            float2 m = p * cell;
            float2 top = size * cell - float2(0.5);
            float4 w = map(min(floor(m) + 0.5, top));
            float2 lit = max(m - float2(0.5, 1.0) * px * cell, float2(0.5));
            float shade = 0.16 * ease($EDGE - 0.1, $EDGE + 0.08, map(floor(lit) + 0.5).a);
            if (w.a < 0.03) return half4(0.0, 0.0, 0.0, half(shade));
            float2 f = fract(m - 0.5);
            float2 i = floor(m - 0.5) + 0.5;
            float2 j = min(i + 1.0, top);
            i = max(i, float2(0.5));
            w = mix(mix(map(i), map(float2(j.x, i.y)), f.x), mix(map(float2(i.x, j.y)), map(j), f.x), f.y);
            if (w.a < 0.03) return half4(0.0, 0.0, 0.0, half(shade));

            float r = w.b / w.a * $R_MAX * px;
            float soft = 0.4 / max(r, 1.0);
            float cover = ease($EDGE - soft, $EDGE + soft, w.a);
            float q = sqrt(clamp((1.0 - w.a / $DEEP) * ${SPREAD * SPREAD}, 0.0, 1.0));
            float2 u = (w.rg / w.a - 0.5) * ${2 * SPREAD};
            // between two drops that flow together the ways from their middles cancel out: flat water
            float2 n = u / max(length(u), 0.25) * q;

            float rim = ease($RIM_FROM, 1.0, q);
            float2 bend = n * r * (rim * $RIM - ${1 - 1 / ZOOM});
            float3 c = float3(seen(p + bend * (1.0 - 0.06 * rim)).r, seen(p + bend).g, seen(p + bend * (1.0 + 0.06 * rim)).b);

            // the light of the screen around, that the water gathers
            float2 a = float2(6.0, 2.0) * px;
            float2 b = float2(-3.0, 9.0) * px;
            float3 light = (seen(p + a) + seen(p - a) + seen(p + a.yx) + seen(p - a.yx) + seen(p + b) + seen(p - b) + seen(p + b.yx) + seen(p - b.yx)) * 0.125 + 0.05;
            float side = dot(n, float2(0.50, 0.86));
            float edge = ease(0.62, 0.97, q);
            // in a mist the water is as light as the mist around it, or it would be a black hole there
            c += (float3(1.0) - c) * haze * (light * $HAZE_LIGHT + $HAZE_ROOM);
            c = c * 1.05 + light * (0.06 + 0.8 * edge * ease(0.1, 0.9, side));
            c += float3(0.84, 0.92, 0.80) * 0.34 * edge * ease(0.35, 0.95, side);
            c *= 1.0 - 0.16 * edge * ease(0.2, 0.9, -side);
            float2 s = n - float2(-0.34, -0.48);
            float glint = max(0.0, 1.0 - dot(s, s) / 0.055);
            c += float3(0.88) * glint * glint * glint * ease(1.0 * px, 3.5 * px, r);
            return half4(half3(clamp(c, 0.0, 1.0) * cover), half(cover + shade * (1.0 - cover)));
        }
    """
}
