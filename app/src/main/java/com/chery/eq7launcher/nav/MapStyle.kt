package com.chery.eq7launcher.nav

/** نمط خريطة محلي بالكامل فوق بلاطات OpenMapTiles، والحروف من assets. */
fun offlineStyle(pack: Pack, light: Boolean, english: Boolean): String {
    fun c(day: String, night: String) = if (light) day else night
    val name = if (english) """["coalesce",["get","name:en"],["get","name:latin"],["get","name"]]"""
    else """["coalesce",["get","name:ar"],["get","name"]]"""
    val halo = c("#ffffff", "#0b1219")
    val text = c("#22344a", "#d5e0e9")

    fun fill(id: String, layer: String, color: String, extra: String = "") =
        """{"id":"$id","type":"fill","source":"omt","source-layer":"$layer",$extra"paint":{"fill-color":"$color"}}"""

    fun road(id: String, classes: String, color: String, minZoom: Int, w10: Double, w18: Double) =
        """{"id":"$id","type":"line","source":"omt","source-layer":"transportation","minzoom":$minZoom,
        "filter":["match",["get","class"],[$classes],true,false],"layout":{"line-cap":"round","line-join":"round"},
        "paint":{"line-color":"$color","line-width":["interpolate",["exponential",1.5],["zoom"],10,$w10,18,$w18]}}"""

    fun label(id: String, layer: String, minZoom: Int, size: Int, filter: String, extra: String = "") =
        """{"id":"$id","type":"symbol","source":"omt","source-layer":"$layer","minzoom":$minZoom,$filter
        "layout":{"text-field":$name,"text-font":["Plex"],"text-size":$size$extra},
        "paint":{"text-color":"$text","text-halo-color":"$halo","text-halo-width":1.6}}"""

    fun only(vararg v: String) = """"filter":["match",["get","class"],[${v.joinToString(",") { "\"$it\"" }}],true,false],"""

    val layers = listOf(
        """{"id":"bg","type":"background","paint":{"background-color":"${c("#eef1f4", "#101a23")}"}}""",
        fill("landcover", "landcover", c("#dcebd6", "#14241f"), only("grass", "wood", "farmland")),
        fill("park", "park", c("#d3e8cc", "#152820")),
        fill("water", "water", c("#aad0ee", "#0a2740")),
        """{"id":"waterway","type":"line","source":"omt","source-layer":"waterway","paint":{"line-color":"${c("#aad0ee", "#0a2740")}","line-width":1.5}}""",
        fill("aeroway", "aeroway", c("#dde1e8", "#1b2733")),
        fill("building", "building", c("#dfe3e8", "#1a2733"), """"minzoom":14,"""),
        road("path", "\"path\",\"track\"", c("#cfd5dd", "#243240"), 14, 0.4, 3.0),
        road("minor", "\"minor\",\"service\"", c("#ffffff", "#2c3d4d"), 12, 0.6, 14.0),
        road("secondary", "\"secondary\",\"tertiary\"", c("#ffffff", "#3d5266"), 9, 1.4, 20.0),
        road("primary", "\"primary\"", c("#ffd98a", "#66809a"), 7, 2.0, 24.0),
        road("motorway", "\"motorway\",\"trunk\"", c("#ffb46b", "#b98a4a"), 5, 2.4, 28.0),
        """{"id":"border","type":"line","source":"omt","source-layer":"boundary","filter":["<=",["get","admin_level"],4],"paint":{"line-color":"#8a7f9e","line-width":1,"line-dasharray":[3,2]}}""",
        label("road-name", "transportation_name", 13, 15, "", ""","symbol-placement":"line""""),
        label("water-name", "water_name", 10, 14, ""),
        label("poi", "poi", 15, 13, only("fuel", "hospital", "parking")),
        label("village", "place", 11, 14, only("village", "suburb", "neighbourhood")),
        label("town", "place", 8, 17, only("town")),
        label("city", "place", 5, 21, only("city"))
    )
    return """{"version":8,"glyphs":"asset://glyphs/{fontstack}/{range}.pbf",
        "sources":{"omt":{"type":"vector","url":"mbtiles://${pack.map.absolutePath}"}},
        "layers":[${layers.joinToString(",")}]}"""
}
