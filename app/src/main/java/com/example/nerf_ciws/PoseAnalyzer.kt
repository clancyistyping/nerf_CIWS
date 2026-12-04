package com.example.nerf_ciws

import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions

/*
 How it works:
 ML kit returns about 33 landmarks (nose, shoulders, hips, knees)
 landmarks are grouped into 3 groups of head, upper and lower.
 Any landmarks that the model isn't confident about are ignored (<50%)
*/

class PoseAnalyzer (
    private val onParts: (Parts) -> Unit,
    private val onError: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val detector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
    )

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val media = image.image ?: return image.close()
        val rotation = image.imageInfo.rotationDegrees
        val sideways = rotation == 90 || rotation == 270
        val width = if (sideways) image.height else image.width
        val height = if (sideways) image.width else image.height

        detector.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { onParts(it.toParts(width, height)) }
            .addOnFailureListener { onError("ERR pose: ${it.message}") }
            .addOnCompleteListener { image.close() } // frame always needs to be released
    }

    fun close() = detector.close()
}

private fun Pose.boxOf(types: List<Int>, padding: Float): Box? {
    val points = types.mapNotNull { getPoseLandmark(it) }
        .filter { it.inFrameLikelihood > 0.5f }
        .map {it.position}
    if (points.size < 2) return null
    val left = points.minOf { it.x }
    val right = points.maxOf { it.x }
    val top = points.minOf { it.y }
    val bottom = points.maxOf { it.y }
    val padX = (right - left) * padding
    val padY = (bottom - top) * padding
    return Box(left - padX, top - padY, right + padX, bottom + padY)
}

private fun Pose.toParts(width: Int, height: Int) = Parts(
    head = boxOf(
        listOf(
            PoseLandmark.NOSE, PoseLandmark.LEFT_EYE, PoseLandmark.RIGHT_EYE,
            PoseLandmark.LEFT_EAR, PoseLandmark.RIGHT_EAR,
        ), padding = 0.5f
    ),
    upper = boxOf(
        listOf(
            PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER,
            PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP,
        ), padding = 0.1f
    ),
    lower = boxOf(
        listOf(
            PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_KNEE, PoseLandmark.RIGHT_KNEE,
            PoseLandmark.LEFT_ANKLE, PoseLandmark.RIGHT_ANKLE,
        ), padding = 0.1f
    ),
    width = width,
    height = height
)
