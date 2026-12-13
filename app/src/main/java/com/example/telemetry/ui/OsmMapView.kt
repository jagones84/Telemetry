/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.location.Geocoder
import android.view.MotionEvent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.preference.PreferenceManager
import com.example.telemetry.data.MapPoi
import com.example.telemetry.data.PoiType
import com.example.telemetry.data.TrajectoryPoint
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.infowindow.InfoWindow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

@Composable
fun OsmMapView(
    modifier: Modifier = Modifier,
    trajectory: List<TrajectoryPoint>,
    autoFollow: Boolean,
    isGripMapMode: Boolean,
    knownPois: List<MapPoi>,
    showPois: Boolean,
    onUpdatePois: (List<MapPoi>) -> Unit,
    initialCenter: GeoPoint? = null,
    initialZoom: Double? = null,
    onMapStateChange: ((GeoPoint, Double) -> Unit)? = null,
    onUserInteraction: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    
    val currentTrajectory by rememberUpdatedState(trajectory)
    val currentIsGripMapMode by rememberUpdatedState(isGripMapMode)
    val trajectoryMaxSpeed = remember(trajectory.size) { maxOf(10f, trajectory.maxOfOrNull { it.speed } ?: 10f) }
    val currentMaxSpeed by rememberUpdatedState(trajectoryMaxSpeed)
    
    var currentBoundingBox by remember { mutableStateOf<BoundingBox?>(null) }
    var currentCenter by remember { mutableStateOf<GeoPoint?>(initialCenter) }
    var currentZoom by remember { mutableStateOf(initialZoom ?: 18.0) }
    
    remember {
        Configuration.getInstance().load(context, PreferenceManager.getDefaultSharedPreferences(context))
        Configuration.getInstance().userAgentValue = context.packageName
        true
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setBuiltInZoomControls(true) 
            
            if (initialCenter != null) {
                controller.setCenter(initialCenter)
                controller.setZoom(initialZoom ?: 18.0)
            } else {
                val startPoint = GeoPoint(41.9028, 12.4964)
                controller.setZoom(4.0)
                controller.setCenter(startPoint)
            }
        }
    }
    
    LaunchedEffect(Unit) {
        if (initialCenter == null && trajectory.isNotEmpty()) {
            val last = trajectory.last()
            mapView.controller.setZoom(18.0)
            mapView.controller.setCenter(GeoPoint(last.lat, last.lon))
        }
    }
    
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    DisposableEffect(mapView) {
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                onMapStateChange?.invoke(mapView.mapCenter as GeoPoint, mapView.zoomLevelDouble)
                currentBoundingBox = mapView.boundingBox
                currentCenter = mapView.mapCenter as GeoPoint
                currentZoom = mapView.zoomLevelDouble
                return false
            }
            override fun onZoom(event: ZoomEvent?): Boolean {
                onMapStateChange?.invoke(mapView.mapCenter as GeoPoint, mapView.zoomLevelDouble)
                currentBoundingBox = mapView.boundingBox
                currentCenter = mapView.mapCenter as GeoPoint
                currentZoom = mapView.zoomLevelDouble
                return false
            }
        }
        mapView.addMapListener(listener)
        
        mapView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                onUserInteraction?.invoke()
            }
            false 
        }
        
        onDispose { 
            mapView.removeMapListener(listener) 
            mapView.setOnTouchListener(null)
        }
    }
    
    LaunchedEffect(trajectory.size, autoFollow) {
        if (autoFollow && trajectory.isNotEmpty()) {
             delay(100)
             currentBoundingBox = mapView.boundingBox
             currentCenter = mapView.mapCenter as GeoPoint
        }
    }

    // Debounced POI Fetching based on zoom
    LaunchedEffect(currentBoundingBox, currentZoom) {
        val zoomLevel = currentZoom
        currentBoundingBox?.let { bbox ->
            if (showPois) {
                delay(1200) // Longer delay to avoid spamming
                val newPois = fetchOverpassPois(bbox, zoomLevel)
                onUpdatePois(newPois)
            }
        }
    }
    
    val poiOverlay = remember { FolderOverlay() }

    LaunchedEffect(knownPois, showPois) {
        poiOverlay.items.clear()
        if (showPois) {
            knownPois.forEach { poi ->
                val marker = Marker(mapView)
                marker.position = GeoPoint(poi.lat, poi.lon)
                marker.title = poi.name
                marker.snippet = poi.type.name.lowercase().replaceFirstChar { it.uppercase() }.replace("_", " ")
                marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                marker.icon = getPoiIcon(context, poi.type)
                poiOverlay.add(marker)
            }
        }
        mapView.invalidate()
    }

    val eventsOverlay = remember {
        MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                val openWindows = poiOverlay.items.filterIsInstance<Marker>().any { it.isInfoWindowShown }
                if (openWindows) {
                    InfoWindow.closeAllInfoWindowsOn(mapView)
                    return true
                }

                p?.let { point ->
                    scope.launch {
                        val addressInfo = withContext(Dispatchers.IO) {
                            try {
                                val geocoder = Geocoder(context, Locale.getDefault())
                                @Suppress("DEPRECATION")
                                val addresses = geocoder.getFromLocation(point.latitude, point.longitude, 1)
                                if (!addresses.isNullOrEmpty()) {
                                    val address = addresses[0]
                                    val sb = StringBuilder()
                                    for (i in 0..address.maxAddressLineIndex) {
                                        sb.append(address.getAddressLine(i)).append("\n")
                                    }
                                    sb.toString().trim()
                                } else {
                                    "No address details found here."
                                }
                            } catch (e: Exception) {
                                "Could not retrieve address: ${e.message}"
                            }
                        }
                        Toast.makeText(context, addressInfo, Toast.LENGTH_LONG).show()
                    }
                }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                return false
            }
        })
    }

    val trajectoryOverlay = remember {
        object : Overlay() {
            override fun draw(c: android.graphics.Canvas?, map: MapView?, shadow: Boolean) {
                if (shadow || c == null || map == null) return
                
                val traj = currentTrajectory
                if (traj.isEmpty()) return
                
                val projection = map.projection
                val paint = Paint().apply {
                    style = Paint.Style.FILL
                    isAntiAlias = true
                }

                val p1 = Point()
                val radius = 8f
                
                for (tp in traj) {
                    projection.toPixels(GeoPoint(tp.lat, tp.lon), p1)
                    
                    if (p1.x < -100 || p1.x > map.width + 100 || p1.y < -100 || p1.y > map.height + 100) {
                        continue
                    }

                    val color = if (currentIsGripMapMode) {
                        val latG = abs(tp.latAccel) / 9.81f
                        val ratio = (latG / 1.0f).coerceIn(0f, 1f)
                        if (ratio < 0.5f) {
                            val r = (255 * (ratio / 0.5f)).toInt()
                            android.graphics.Color.rgb(r, 255, 0)
                        } else {
                            val g = (255 * (1f - (ratio - 0.5f) / 0.5f)).toInt()
                            android.graphics.Color.rgb(255, g, 0)
                        }
                    } else {
                        val maxSpeed = currentMaxSpeed 
                        val ratio = (tp.speed / maxSpeed).coerceIn(0f, 1f)
                        if (ratio < 0.5f) {
                            val g = (255 * (ratio / 0.5f)).toInt()
                            val b = (255 * (1f - ratio / 0.5f)).toInt()
                            android.graphics.Color.rgb(0, g, b)
                        } else {
                            val r = (255 * ((ratio - 0.5f) / 0.5f)).toInt()
                            val g = (255 * (1f - (ratio - 0.5f) / 0.5f)).toInt()
                            android.graphics.Color.rgb(r, g, 0)
                        }
                    }
                    
                    paint.color = color
                    c.drawCircle(p1.x.toFloat(), p1.y.toFloat(), radius, paint)
                }
                
                if (traj.isNotEmpty()) {
                    val last = traj.last()
                    projection.toPixels(GeoPoint(last.lat, last.lon), p1)
                    paint.color = android.graphics.Color.RED
                    paint.style = Paint.Style.FILL
                    c.drawCircle(p1.x.toFloat(), p1.y.toFloat(), 15f, paint)
                    paint.style = Paint.Style.STROKE
                    paint.color = android.graphics.Color.BLACK
                    paint.strokeWidth = 3f
                    c.drawCircle(p1.x.toFloat(), p1.y.toFloat(), 15f, paint)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!mapView.overlays.contains(eventsOverlay)) {
            mapView.overlays.add(0, eventsOverlay)
        }
        if (!mapView.overlays.contains(trajectoryOverlay)) {
            mapView.overlays.add(trajectoryOverlay)
        }
        if (!mapView.overlays.contains(poiOverlay)) {
            mapView.overlays.add(poiOverlay)
        }
    }

    LaunchedEffect(trajectory.size, isGripMapMode, autoFollow) {
        mapView.invalidate()
        
        if (autoFollow && trajectory.isNotEmpty()) {
            val last = trajectory.last()
            mapView.controller.animateTo(GeoPoint(last.lat, last.lon))
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier
    )
}

suspend fun fetchOverpassPois(box: BoundingBox, zoom: Double): List<MapPoi> = withContext(Dispatchers.IO) {
    if (zoom <= 13.0) return@withContext emptyList()

    try {
        val limit = 500 
        
        val majorPois = """
            nwr["amenity"="fuel"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
            nwr["amenity"="parking"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
            nwr["tourism"~"hotel|motel|guest_house|hostel"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
        """.trimIndent()
        
        val minorPois = if (zoom > 15.0) """
              nwr["amenity"~"restaurant|cafe|fast_food"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
              nwr["amenity"~"bar|pub"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
              nwr["shop"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
              nwr["amenity"~"bank|atm"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
              nwr["amenity"~"pharmacy|hospital"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
              nwr["amenity"="police"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
              nwr["tourism"~"museum|viewpoint|attraction"](${box.latSouth},${box.lonWest},${box.latNorth},${box.lonEast});
        """.trimIndent() else ""
        
        val query = """
            [out:json][timeout:30];
            (
              $majorPois
              $minorPois
            );
            out center $limit;
        """.trimIndent()
        
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://overpass-api.de/api/interpreter?data=$encodedQuery")
        
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.requestMethod = "GET"
        
        if (connection.responseCode == 200) {
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                response.append(line)
            }
            reader.close()
            
            parseOverpassResponse(response.toString())
        } else {
            emptyList()
        }
    } catch (e: Exception) {
        emptyList()
    }
}

fun parseOverpassResponse(jsonStr: String): List<MapPoi> {
    val pois = ArrayList<MapPoi>()
    try {
        val gson = Gson()
        val jsonObject = gson.fromJson(jsonStr, JsonObject::class.java)
        val elements = jsonObject.getAsJsonArray("elements")
        
        elements.forEach { element ->
            val elObj = element.asJsonObject
            
            var lat = 0.0
            var lon = 0.0
            var hasCoords = false
            
            if (elObj.has("lat") && elObj.has("lon")) {
                lat = elObj.get("lat").asDouble
                lon = elObj.get("lon").asDouble
                hasCoords = true
            } else if (elObj.has("center")) {
                val center = elObj.getAsJsonObject("center")
                lat = center.get("lat").asDouble
                lon = center.get("lon").asDouble
                hasCoords = true
            }

            if (hasCoords && elObj.has("tags")) {
                val tags = elObj.getAsJsonObject("tags")
                val amenity = tags.get("amenity")?.asString ?: ""
                val shop = tags.get("shop")?.asString ?: ""
                val tourism = tags.get("tourism")?.asString ?: ""
                
                val type = when {
                    amenity == "fuel" -> PoiType.FUEL
                    amenity == "parking" -> {
                        val fee = tags.get("fee")?.asString
                        if (fee == "no") PoiType.PARKING_FREE else PoiType.PARKING_PAID
                    }
                    amenity == "restaurant" || amenity == "cafe" || amenity == "fast_food" -> PoiType.FOOD
                    amenity == "bar" || amenity == "pub" -> PoiType.BAR
                    amenity == "bank" || amenity == "atm" -> PoiType.BANK
                    amenity == "pharmacy" || amenity == "hospital" -> PoiType.MEDICAL
                    amenity == "police" -> PoiType.POLICE
                    shop.isNotEmpty() -> PoiType.SHOP
                    tourism == "hotel" || tourism == "hostel" || tourism == "motel" || tourism == "guest_house" -> PoiType.HOTEL
                    tourism == "museum" || tourism == "viewpoint" || tourism == "attraction" -> PoiType.TOURISM
                    else -> PoiType.UNKNOWN
                }
                
                if (type != PoiType.UNKNOWN) {
                    val name = tags.get("name")?.asString 
                        ?: type.name.lowercase().replaceFirstChar { it.uppercase() }.replace("_", " ")

                    pois.add(MapPoi(
                        id = elObj.get("id").asLong,
                        lat = lat,
                        lon = lon,
                        type = type,
                        name = name
                    ))
                }
            }
        }
    } catch (e: Exception) {
        // ignore
    }
    return pois
}

fun getPoiIcon(context: Context, type: PoiType): Drawable {
    val size = 56
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    
    // Circle background
    paint.color = when (type) {
        PoiType.FUEL -> android.graphics.Color.rgb(255, 140, 0) // Dark Orange
        PoiType.FOOD -> android.graphics.Color.rgb(34, 139, 34) // Forest Green
        PoiType.BAR -> android.graphics.Color.rgb(148, 0, 211)  // Dark Violet
        PoiType.PARKING_FREE -> android.graphics.Color.rgb(0, 200, 0) // Green
        PoiType.PARKING_PAID -> android.graphics.Color.rgb(0, 100, 255) // Blue
        PoiType.HOTEL -> android.graphics.Color.rgb(255, 0, 255) // Magenta
        PoiType.SHOP -> android.graphics.Color.rgb(255, 105, 180) // Hot Pink
        PoiType.BANK -> android.graphics.Color.rgb(0, 100, 0) // Dark Green
        PoiType.MEDICAL -> android.graphics.Color.RED 
        PoiType.POLICE -> android.graphics.Color.BLACK
        PoiType.TOURISM -> android.graphics.Color.rgb(139, 69, 19) // Brown
        else -> android.graphics.Color.GRAY
    }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
    
    // Border
    paint.style = Paint.Style.STROKE
    paint.color = android.graphics.Color.WHITE
    paint.strokeWidth = 4f
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2, paint)
    
    // Text
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    paint.textSize = 28f
    paint.textAlign = Paint.Align.CENTER
    val letter = when (type) {
        PoiType.FUEL -> "F"
        PoiType.FOOD -> "R"
        PoiType.BAR -> "B"
        PoiType.PARKING_FREE -> "P"
        PoiType.PARKING_PAID -> "$"
        PoiType.HOTEL -> "H"
        PoiType.SHOP -> "S"
        PoiType.BANK -> "$"
        PoiType.MEDICAL -> "+"
        PoiType.POLICE -> "!"
        PoiType.TOURISM -> "*"
        else -> "?"
    }
    
    // Centering Text
    val xPos = size / 2f
    val yPos = (size / 2f) - ((paint.descent() + paint.ascent()) / 2)
    
    canvas.drawText(letter, xPos, yPos, paint)
    
    return BitmapDrawable(context.resources, bitmap)
}
