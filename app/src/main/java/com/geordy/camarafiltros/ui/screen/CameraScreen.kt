package com.geordy.camarafiltros.ui.screen

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrixColorFilter
import android.graphics.RectF
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.View
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.geordy.camarafiltros.model.CameraFilter
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private const val TAG = "CameraScreen"

/**
 * Pantalla principal de la cámara con filtros.
 * Muestra la vista previa de la cámara ocupando toda la pantalla,
 * con un indicador del filtro activo en la parte superior,
 * botón de volteo de cámara y botones de selección de filtro en la parte inferior.
 */
@Composable
fun CameraScreen() {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf(CameraFilter.NORMAL) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var showFlash by remember { mutableStateOf(false) }

    // Referencia al ImageCapture que se configura dentro de CameraPreview
    val imageCaptureRef = remember { mutableStateOf<ImageCapture?>(null) }

    // Estado de caras detectadas para el filtro de emojis
    var detectedFaces by remember { mutableStateOf<List<FaceData>>(emptyList()) }

    // Efecto flash al tomar foto
    LaunchedEffect(showFlash) {
        if (showFlash) {
            delay(200)
            showFlash = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Vista previa de la cámara con filtro aplicado en tiempo real
        // key() fuerza la recreación del composable al cambiar de cámara
        key(useFrontCamera) {
            CameraPreview(
                filter = selectedFilter,
                useFrontCamera = useFrontCamera,
                onImageCaptureReady = { imageCaptureRef.value = it },
                onFacesDetected = { faces -> detectedFaces = faces },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Overlay de emojis sobre las caras detectadas
        if (selectedFilter == CameraFilter.EMOJI && detectedFaces.isNotEmpty()) {
            EmojiOverlay(
                faces = detectedFaces,
                isFrontCamera = useFrontCamera,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Efecto flash blanco al capturar
        AnimatedVisibility(
            visible = showFlash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
            )
        }

        // Controles superpuestos sobre la vista previa
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Fila superior: indicador de filtro + botón voltear cámara
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Indicador del filtro activo
                FilterIndicator(filter = selectedFilter)

                // Botón para voltear la cámara (frontal/trasera)
                FlipCameraButton(
                    useFrontCamera = useFrontCamera,
                    onFlip = { useFrontCamera = !useFrontCamera }
                )
            }

            // Parte inferior: botón de captura + selector de filtros
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Botón de captura de foto
                CaptureButton(
                    onClick = {
                        imageCaptureRef.value?.let { imageCapture ->
                            showFlash = true
                            takePhoto(
                                context = context,
                                imageCapture = imageCapture,
                                filter = selectedFilter
                            )
                        }
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Selector de filtros con botones
                FilterSelector(
                    selectedFilter = selectedFilter,
                    onFilterSelected = { selectedFilter = it }
                )
            }
        }
    }
}

/**
 * Composable que configura y muestra la vista previa de CameraX.
 *
 * Utiliza dos casos de uso de CameraX:
 * - Preview: para mostrar la vista previa en tiempo real en un PreviewView.
 * - ImageAnalysis: para procesar cada frame a nivel de píxeles.
 *
 * El filtro visual se aplica mediante un ColorMatrix sobre la capa de
 * hardware del PreviewView, lo que permite un filtrado eficiente en GPU.
 */
@Composable
private fun CameraPreview(
    filter: CameraFilter,
    useFrontCamera: Boolean,
    onImageCaptureReady: (ImageCapture) -> Unit,
    onFacesDetected: (List<FaceData>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    // Referencia mutable al filtro actual, accesible desde el hilo del analyzer
    val filterRef = remember { mutableStateOf(CameraFilter.NORMAL) }
    filterRef.value = filter

    // Configurar detector de caras de ML Kit
    val faceDetectorOptions = remember {
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.15f)
            .build()
    }
    val faceDetector = remember { FaceDetection.getClient(faceDetectorOptions) }

    // Liberar recursos al eliminar este composable
    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
            faceDetector.close()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                try {
                    val cameraProvider = cameraProviderFuture.get()

                    // Caso de uso 1: Vista previa en tiempo real
                    val preview = Preview.Builder()
                        .build()
                        .also { it.surfaceProvider = previewView.surfaceProvider }

                    // Caso de uso 2: Análisis de imagen (procesamiento de frames + detección facial)
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { analysis ->
                            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                val currentFilter = filterRef.value

                                if (currentFilter == CameraFilter.EMOJI) {
                                    // Detección facial con ML Kit
                                    detectFaces(imageProxy, faceDetector, onFacesDetected)
                                } else {
                                    onFacesDetected(emptyList())
                                    // Procesamiento de filtros de color
                                    processImageFrame(imageProxy, currentFilter)
                                    imageProxy.close()
                                }
                            }
                        }

                    // Caso de uso 3: Captura de imagen (tomar foto)
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()

                    // Exponer la referencia de ImageCapture al composable padre
                    onImageCaptureReady(imageCapture)

                    // Selecionar cámara frontal o trasera
                    val cameraSelector = if (useFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    // Desvincular todos los casos de uso previos y vincular los nuevos
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        cameraSelector,
                        preview,
                        imageAnalysis,
                        imageCapture
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Error al configurar la cámara", e)
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        update = { previewView ->
            // Aplicar el filtro visual sobre el PreviewView usando ColorMatrix
            // en la capa de hardware (procesamiento eficiente en GPU)
            applyFilterToView(previewView, filter)
        },
        modifier = modifier
    )
}

/**
 * Aplica el ColorMatrix del filtro seleccionado al PreviewView.
 * Utiliza el layer de hardware del View para filtrado eficiente en GPU.
 *
 * @param view PreviewView sobre el que se aplica el filtro
 * @param filter Filtro actualmente seleccionado
 */
private fun applyFilterToView(view: PreviewView, filter: CameraFilter) {
    if (filter == CameraFilter.NORMAL || filter == CameraFilter.EMOJI) {
        // Sin filtro de color: desactivar la capa de hardware
        view.setLayerType(View.LAYER_TYPE_NONE, null)
    } else {
        // Con filtro: aplicar ColorMatrix en la capa de hardware
        val paint = android.graphics.Paint().apply {
            colorFilter = ColorMatrixColorFilter(filter.getColorMatrix())
        }
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }
}

/**
 * Procesa un frame capturado por ImageAnalysis.
 * Convierte el ImageProxy a Bitmap y aplica el filtro a nivel de píxeles,
 * demostrando el procesamiento de imagen en cada frame.
 *
 * @param imageProxy Frame capturado por ImageAnalysis
 * @param filter Filtro a aplicar sobre el frame
 */
private fun processImageFrame(imageProxy: ImageProxy, filter: CameraFilter) {
    if (filter == CameraFilter.NORMAL || filter == CameraFilter.EMOJI) return

    try {
        // Convertir el frame (YUV_420_888) a Bitmap (ARGB_8888)
        val bitmap = imageProxy.toBitmap()

        // Aplicar filtro a nivel de píxel sobre el bitmap
        // Esto demuestra el procesamiento básico de píxeles para cada filtro:
        // - Blanco y negro: conversión a escala de grises usando luminancia
        // - Sepia: transformación de color con coeficientes de tono sepia
        // - Inversión: complemento de cada canal de color (255 - valor)
        val filteredBitmap = filter.applyToBitmap(bitmap)

        // Liberar los bitmaps procesados
        // La visualización en tiempo real se maneja mediante el ColorMatrix
        // aplicado en el PreviewView (más eficiente para display continuo)
        bitmap.recycle()
        filteredBitmap.recycle()
    } catch (e: Exception) {
        Log.e(TAG, "Error al procesar frame", e)
    }
}

/**
 * Indicador visual del filtro actualmente activo.
 * Se muestra como una etiqueta semitransparente en la parte superior de la pantalla.
 */
@Composable
private fun FilterIndicator(filter: CameraFilter) {
    Text(
        text = "Filtro: ${filter.displayName}",
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(
                color = Color.Black.copy(alpha = 0.5f),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/**
 * Botón circular para voltear entre la cámara frontal y trasera.
 * Muestra un icono de texto que indica la acción de cambio.
 */
@Composable
private fun FlipCameraButton(
    useFrontCamera: Boolean,
    onFlip: () -> Unit
) {
    IconButton(
        onClick = onFlip,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                color = Color.Black.copy(alpha = 0.5f),
                shape = CircleShape
            ),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = Color.White
        )
    ) {
        Text(
            text = if (useFrontCamera) "⟲" else "⟳",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Toma una foto usando ImageCapture, aplica el filtro seleccionado y la guarda en la galería.
 *
 * @param context Contexto de la aplicación
 * @param imageCapture Instancia de ImageCapture configurada con CameraX
 * @param filter Filtro activo a aplicar sobre la imagen capturada
 */
private fun takePhoto(
    context: android.content.Context,
    imageCapture: ImageCapture,
    filter: CameraFilter
) {
    // Crear archivo temporal para la captura original
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val photoFile = File(
        context.cacheDir,
        "IMG_${timestamp}.jpg"
    )

    val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

    imageCapture.takePicture(
        outputOptions,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                try {
                    // Leer la imagen capturada como Bitmap
                    val originalBitmap = BitmapFactory.decodeFile(photoFile.absolutePath)

                    // Aplicar el filtro seleccionado a nivel de píxeles
                    val filteredBitmap = filter.applyToBitmap(originalBitmap)

                    // Guardar en la galería usando MediaStore
                    val contentValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, "CamaraFiltros_${timestamp}.jpg")
                        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                        put(
                            MediaStore.MediaColumns.RELATIVE_PATH,
                            Environment.DIRECTORY_PICTURES + "/CamaraFiltros"
                        )
                    }

                    val uri = context.contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        contentValues
                    )

                    uri?.let {
                        context.contentResolver.openOutputStream(it)?.use { outputStream ->
                            filteredBitmap.compress(
                                Bitmap.CompressFormat.JPEG,
                                95,
                                outputStream
                            )
                        }
                    }

                    // Liberar recursos
                    if (filteredBitmap != originalBitmap) {
                        originalBitmap.recycle()
                    }
                    filteredBitmap.recycle()
                    photoFile.delete()

                    Toast.makeText(
                        context,
                        "Foto guardada en Galería/CamaraFiltros",
                        Toast.LENGTH_SHORT
                    ).show()

                    Log.d(TAG, "Foto guardada exitosamente: $uri")
                } catch (e: Exception) {
                    Log.e(TAG, "Error al procesar la foto capturada", e)
                    Toast.makeText(
                        context,
                        "Error al guardar la foto",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e(TAG, "Error al capturar foto", exception)
                Toast.makeText(
                    context,
                    "Error al capturar la foto",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    )
}

/**
 * Datos de una cara detectada, normalizados al rango [0, 1].
 *
 * @param boundingBox Rectángulo delimitador normalizado (0..1)
 * @param smilingProbability Probabilidad de sonrisa (0..1), o null si no disponible
 * @param leftEyeOpenProbability Probabilidad de ojo izquierdo abierto
 * @param rightEyeOpenProbability Probabilidad de ojo derecho abierto
 * @param imageWidth Ancho de la imagen de análisis (para cálculo de coordenadas)
 * @param imageHeight Alto de la imagen de análisis
 */
data class FaceData(
    val boundingBox: RectF,
    val smilingProbability: Float?,
    val leftEyeOpenProbability: Float?,
    val rightEyeOpenProbability: Float?,
    val imageWidth: Int,
    val imageHeight: Int
)

/**
 * Detecta caras en el frame usando ML Kit Face Detection.
 * Convierte las coordenadas de las caras detectadas a formato normalizado
 * y las reporta al composable padre para dibujar emojis.
 *
 * @param imageProxy Frame capturado por ImageAnalysis
 * @param faceDetector Cliente de ML Kit Face Detection
 * @param onFacesDetected Callback con lista de caras detectadas
 */
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
private fun detectFaces(
    imageProxy: ImageProxy,
    faceDetector: com.google.mlkit.vision.face.FaceDetector,
    onFacesDetected: (List<FaceData>) -> Unit
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }

    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

    faceDetector.process(inputImage)
        .addOnSuccessListener { faces ->
            val imageWidth = inputImage.width
            val imageHeight = inputImage.height

            val faceDataList = faces.map { face ->
                val box = face.boundingBox
                // Normalizar coordenadas al rango [0, 1]
                FaceData(
                    boundingBox = RectF(
                        box.left.toFloat() / imageWidth,
                        box.top.toFloat() / imageHeight,
                        box.right.toFloat() / imageWidth,
                        box.bottom.toFloat() / imageHeight
                    ),
                    smilingProbability = face.smilingProbability,
                    leftEyeOpenProbability = face.leftEyeOpenProbability,
                    rightEyeOpenProbability = face.rightEyeOpenProbability,
                    imageWidth = imageWidth,
                    imageHeight = imageHeight
                )
            }
            onFacesDetected(faceDataList)
        }
        .addOnFailureListener { e ->
            Log.e(TAG, "Error en detección facial", e)
            onFacesDetected(emptyList())
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}

/**
 * Selecciona el emoji apropiado según la expresión facial detectada.
 * - Guiñando un ojo → 😜
 * - Sonriendo mucho → 😄
 * - Sonrisa ligera → 😊
 * - Ojos cerrados → 😴
 * - Sin expresión definida → 😎
 */
private fun getEmojiForFace(face: FaceData): String {
    val smiling = face.smilingProbability ?: 0f
    val leftEye = face.leftEyeOpenProbability ?: 1f
    val rightEye = face.rightEyeOpenProbability ?: 1f

    return when {
        // Un ojo cerrado y otro abierto → guiño
        (leftEye < 0.3f && rightEye > 0.6f) || (rightEye < 0.3f && leftEye > 0.6f) -> "😜"
        // Sonrisa amplia
        smiling > 0.8f -> "😄"
        // Sonrisa ligera
        smiling > 0.4f -> "😊"
        // Ambos ojos cerrados
        leftEye < 0.3f && rightEye < 0.3f -> "😴"
        // Default: cool
        else -> "😎"
    }
}

/**
 * Composable que dibuja emojis sobre las caras detectadas.
 * Usa Canvas nativo para renderizar el texto del emoji en la posición de cada cara.
 * Las coordenadas están normalizadas y se escalan al tamaño del Canvas.
 * Para la cámara frontal, se espeja horizontalmente la coordenada X.
 */
@Composable
private fun EmojiOverlay(
    faces: List<FaceData>,
    isFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val canvasWidth = size.width
        val canvasHeight = size.height

        faces.forEach { face ->
            val box = face.boundingBox

            // Calcular posición y tamaño en coordenadas del canvas
            val left = if (isFrontCamera) {
                // Espejar horizontalmente para cámara frontal
                (1f - box.right) * canvasWidth
            } else {
                box.left * canvasWidth
            }
            val top = box.top * canvasHeight
            val faceWidth = (box.right - box.left) * canvasWidth
            val faceHeight = (box.bottom - box.top) * canvasHeight

            // Seleccionar emoji según la expresión
            val emoji = getEmojiForFace(face)

            // Dibujar el emoji centrado sobre la cara
            val textPaint = android.graphics.Paint().apply {
                textSize = faceHeight * 0.8f
                textAlign = android.graphics.Paint.Align.CENTER
            }

            val centerX = left + faceWidth / 2
            val centerY = top + faceHeight * 0.65f

            drawContext.canvas.nativeCanvas.drawText(
                emoji,
                centerX,
                centerY,
                textPaint
            )
        }
    }
}

/**
 * Botón circular grande para tomar fotos.
 * Se muestra centrado con un diseño de doble anillo blanco.
 */
@Composable
private fun CaptureButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        // Anillo exterior
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .border(3.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            // Botón interior
            IconButton(
                onClick = onClick,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.White, CircleShape),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.White
                )
            ) {
                // Vacío - el botón blanco es el indicador visual
            }
        }
    }
}

/**
 * Selector de filtros con botones.
 * Muestra un botón por cada filtro disponible.
 * El botón del filtro activo se resalta visualmente.
 */
@Composable
private fun FilterSelector(
    selectedFilter: CameraFilter,
    onFilterSelected: (CameraFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = Color.Black.copy(alpha = 0.4f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(8.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraFilter.entries.forEach { filter ->
            val isSelected = filter == selectedFilter
            Button(
                onClick = { onFilterSelected(filter) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSelected) Color.White
                    else Color.White.copy(alpha = 0.2f),
                    contentColor = if (isSelected) Color.Black
                    else Color.White
                ),
                modifier = if (isSelected) {
                    Modifier.border(2.dp, Color.White, RoundedCornerShape(20.dp))
                } else {
                    Modifier
                }
            ) {
                Text(
                    text = filter.displayName,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}
