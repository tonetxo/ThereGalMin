package gal.theregalmin.utils

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp

/**
 * Filtro One Euro para suavizado de sinais ruidosos.
 * Baseado en http://crystal.univ-lille.fr/~casiez/1euro/
 *
 * @param minCutoff Frecuencia de corte mínima (Hz).
 * @param beta Coeficiente de velocidade.
 * @param dCutoff Frecuencia de corte para a derivada (Hz).
 */
class OneEuroFilter(
    private val minCutoff: Float = 1.0f,
    private val beta: Float = 0.0f,
    private val dCutoff: Float = 1.0f
) {
    private var xPrev: Float? = null
    private var dxPrev: Float = 0.0f
    private var tPrev: Long? = null

    fun filter(value: Float, timestampMs: Long = System.currentTimeMillis()): Float {
        // Se non hai datos previos, devolver o valor actual
        if (tPrev == null || xPrev == null) {
            xPrev = value
            dxPrev = 0.0f
            tPrev = timestampMs
            return value
        }

        // Calcular dt en segundos
        val t = timestampMs
        val dt = (t - tPrev!!) / 1000.0f
        
        // Evitar división por cero ou dt negativo/moi pequeno
        if (dt <= 0.0f) return xPrev!!

        // Calcular a derivada filtrada (velocidade)
        val dx = (value - xPrev!!) / dt
        val edx = lowPassFilter(dx, dxPrev, getAlpha(dt, dCutoff))
        
        // Calcular o cutoff dinámico baseada na velocidade
        val cutoff = minCutoff + beta * abs(edx)
        
        // Filtrar o valor
        val x = lowPassFilter(value, xPrev!!, getAlpha(dt, cutoff))

        // Actualizar estado
        xPrev = x
        dxPrev = edx
        tPrev = t

        return x
    }
    
    fun reset() {
        xPrev = null
        dxPrev = 0.0f
        tPrev = null
    }

    private fun lowPassFilter(x: Float, xPrev: Float, alpha: Float): Float {
        return alpha * x + (1.0f - alpha) * xPrev
    }

    private fun getAlpha(dt: Float, cutoff: Float): Float {
        val tau = 1.0f / (2.0f * Math.PI.toFloat() * cutoff)
        return 1.0f / (1.0f + tau / dt)
    }
}
