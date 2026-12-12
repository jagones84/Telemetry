/*
Copyright © 2025 Giovanni Mauceri. All Rights Reserved.
*/
package com.example.telemetry.data

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

data class IdentificationResult(
    val params: CarParameters,
    val initialError: Float,
    val finalError: Float,
    val iterations: Int,
    val message: String
)

object IdentificationOptimizer {

    // Step 1: Geometric / Sensor Error Identification (On Table)
    // Minimizes the correlation between Acceleration and Measured Road Angles
    // Target: Road Pitch/Roll should be 0.
    // Uses Hybrid Global Optimization (GA + Local Search) as requested.
    fun identifyGeometricParameters(
        samples: List<SuspensionSample>,
        currentParams: CarParameters
    ): IdentificationResult {
        if (samples.isEmpty()) return IdentificationResult(currentParams, 0f, 0f, 0, "No Data Collected")

        // Optimization Variables:
        // 1. Pitch Correction Factor (Kp)
        // 2. Pitch Offset (Op)
        // 3. Roll Correction Factor (Kr)
        // 4. Roll Offset (Or)
        
        // Model: Road_Pitch = Measured_Pitch - (Op + Kp * LongAccel)
        // Goal: Road_Pitch -> 0
        
        // Bounds
        val minK = -5.0f; val maxK = 5.0f
        val minO = -10.0f; val maxO = 10.0f
        
        data class GenotypeGeo(val kp: Float, val op: Float, val kr: Float, val or: Float)
        
        fun randomGenotype() = GenotypeGeo(
            Random.nextFloat() * (maxK - minK) + minK,
            Random.nextFloat() * (maxO - minO) + minO,
            Random.nextFloat() * (maxK - minK) + minK,
            Random.nextFloat() * (maxO - minO) + minO
        )

        fun evaluate(g: GenotypeGeo): Float {
            var errorSum = 0.0
            for (s in samples) {
                val p = s.pitch
                val r = s.roll
                val ax = s.latAccel
                val ay = s.longAccel
                
                val estRoadP = p - (g.op + g.kp * ay)
                val estRoadR = r - (g.or + g.kr * ax)
                
                errorSum += (estRoadP * estRoadP + estRoadR * estRoadR)
            }
            return sqrt(errorSum / samples.size).toFloat()
        }

        // GA Parameters
        val populationSize = 100
        val generations = 30
        val mutationRate = 0.2f
        val eliteCount = 10
        
        // Initial Population
        var population = MutableList(populationSize) { randomGenotype() }
        // Inject current
        population[0] = GenotypeGeo(currentParams.pitchAccelCorrectionFactor, currentParams.pitchOffsetDeg, currentParams.rollAccelCorrectionFactor, currentParams.rollOffsetDeg)
        // Inject Zero
        population[1] = GenotypeGeo(0f, 0f, 0f, 0f)

        var bestGenotype = population[0]
        var bestError = evaluate(bestGenotype)
        val initialErrorVal = bestError

        // GA Loop
        for (gen in 0 until generations) {
            val scored = population.map { it to evaluate(it) }.sortedBy { it.second }
            bestGenotype = scored[0].first
            bestError = scored[0].second
            
            val newPop = mutableListOf<GenotypeGeo>()
            // Elitism
            newPop.addAll(scored.take(eliteCount).map { it.first })
            
            while (newPop.size < populationSize) {
                val p1 = scored[Random.nextInt(populationSize / 2)].first
                val p2 = scored[Random.nextInt(populationSize / 2)].first
                
                var cKp = if (Random.nextBoolean()) p1.kp else p2.kp
                var cOp = if (Random.nextBoolean()) p1.op else p2.op
                var cKr = if (Random.nextBoolean()) p1.kr else p2.kr
                var cOr = if (Random.nextBoolean()) p1.or else p2.or
                
                if (Random.nextFloat() < mutationRate) {
                    cKp += (Random.nextFloat() - 0.5f) * (maxK - minK) * 0.1f
                    cOp += (Random.nextFloat() - 0.5f) * (maxO - minO) * 0.1f
                    cKr += (Random.nextFloat() - 0.5f) * (maxK - minK) * 0.1f
                    cOr += (Random.nextFloat() - 0.5f) * (maxO - minO) * 0.1f
                }
                
                newPop.add(GenotypeGeo(
                    cKp.coerceIn(minK, maxK),
                    cOp.coerceIn(minO, maxO),
                    cKr.coerceIn(minK, maxK),
                    cOr.coerceIn(minO, maxO)
                ))
            }
            population = newPop
        }
        
        // Stage 2: Aggressive Local Search (Pattern Search / Direct Search)
        var currentG = bestGenotype
        var currentErr = bestError
        var stepScale = 0.05f 
        
        for (i in 0 until 100) {
            var improved = false
            
            val kRange = maxK - minK
            val oRange = maxO - minO
            
            val neighbors = listOf(
                currentG.copy(kp = (currentG.kp + kRange * stepScale).coerceIn(minK, maxK)),
                currentG.copy(kp = (currentG.kp - kRange * stepScale).coerceIn(minK, maxK)),
                currentG.copy(op = (currentG.op + oRange * stepScale).coerceIn(minO, maxO)),
                currentG.copy(op = (currentG.op - oRange * stepScale).coerceIn(minO, maxO)),
                currentG.copy(kr = (currentG.kr + kRange * stepScale).coerceIn(minK, maxK)),
                currentG.copy(kr = (currentG.kr - kRange * stepScale).coerceIn(minK, maxK)),
                currentG.copy(or = (currentG.or + oRange * stepScale).coerceIn(minO, maxO)),
                currentG.copy(or = (currentG.or - oRange * stepScale).coerceIn(minO, maxO))
            )
            
            for (cand in neighbors) {
                val err = evaluate(cand)
                if (err < currentErr) {
                    currentErr = err
                    currentG = cand
                    improved = true
                }
            }
            
            if (!improved) stepScale *= 0.5f
            if (stepScale < 0.00001f) break
        }
        
        val message = """
            Geometric ID Found:
            Pitch Compliance: %.3f °/g
            Pitch Offset: %.3f °
            Roll Compliance: %.3f °/g
            Roll Offset: %.3f °
            RMSE: %.4f° (was %.4f°)
        """.trimIndent().format(currentG.kp, currentG.op, currentG.kr, currentG.or, currentErr, initialErrorVal)

        return IdentificationResult(
            params = currentParams.copy(
                pitchAccelCorrectionFactor = currentG.kp,
                pitchOffsetDeg = currentG.op,
                rollAccelCorrectionFactor = currentG.kr,
                rollOffsetDeg = currentG.or,
                isGeometricIdentificationDone = true
            ),
            initialError = initialErrorVal,
            finalError = currentErr,
            iterations = generations + 100,
            message = message
        )
    }

    // Step 2: Physical Parameter Identification (In Car)
    // Uses Genetic Algorithm + Local Search to match Physics Model to Sensor Data
    fun identifyPhysicalParameters(
        samples: List<SuspensionSample>,
        currentParams: CarParameters,
        engine: VehiclePhysicsEngine
    ): IdentificationResult {
        if (samples.size < 50) return IdentificationResult(currentParams, 0f, 0f, 0, "Insufficient Data (<50 samples)")

        // Params to optimize: Stiffness (K), Damping (D), Roll Center (H)
        // Bounds
        val minK = 10000f; val maxK = 100000f
        val minD = 0.1f; val maxD = 1.2f
        val minH = 0.0f; val maxH = currentParams.cgHeightM * 0.9f // Below CG
        
        // GA Parameters
        val populationSize = 50
        val generations = 20
        val mutationRate = 0.2f
        val eliteCount = 5

        data class Genotype(val k: Float, val d: Float, val h: Float)
        
        fun randomGenotype() = Genotype(
            Random.nextFloat() * (maxK - minK) + minK,
            Random.nextFloat() * (maxD - minD) + minD,
            Random.nextFloat() * (maxH - minH) + minH
        )
        
        // Initial Population
        var population = MutableList(populationSize) { randomGenotype() }
        // Inject current params
        population[0] = Genotype(currentParams.suspensionSpringRateNperM, currentParams.suspensionDampingRatio, currentParams.suspensionRollCenterHeightM)

        fun evaluate(g: Genotype): Float {
            val testParams = currentParams.copy(
                suspensionSpringRateNperM = g.k,
                suspensionDampingRatio = g.d,
                suspensionRollCenterHeightM = g.h
            )
            
            var errorSum = 0.0
            var lastState = VehicleDynamicState()
            
            // Run simulation
            for (i in 1 until samples.size) {
                val prev = samples[i-1]
                val curr = samples[i]
                val dt = (curr.timestampNano - prev.timestampNano) / 1_000_000_000.0f
                if (dt <= 0 || dt > 0.5f) continue
                
                val accelInput = SensorData.Accelerometer(curr.latAccel, curr.longAccel, 0f)
                val gravityInput = SensorData.Accelerometer(0f, curr.gravityY, 9.81f)
                
                // Run model
                val nextState = engine.runSuspensionModel(
                    dt = dt,
                    prevState = lastState,
                    accelKinematic = accelInput,
                    gravitySensorVal = gravityInput,
                    speedMs = curr.speedMs,
                    params = testParams
                )
                lastState = nextState
                
                // Error Definition:
                // We assume level terrain => Road Pitch = 0, Road Roll = 0.
                // Measured Pitch = Road Pitch + Susp Pitch + Correction.
                // So Road Pitch = Measured Pitch - Correction - Susp Pitch.
                // We want Road Pitch -> 0.
                
                val correctionP = testParams.pitchAccelCorrectionFactor * curr.longAccel + testParams.pitchOffsetDeg
                val correctionR = testParams.rollAccelCorrectionFactor * curr.latAccel + testParams.rollOffsetDeg
                
                val modeledSuspP = nextState.suspensionPitchDeg
                val modeledSuspR = nextState.suspensionRollDeg
                
                val estimatedRoadP = curr.pitch - correctionP - modeledSuspP
                val estimatedRoadR = curr.roll - correctionR - modeledSuspR
                
                errorSum += (estimatedRoadP * estimatedRoadP) + (estimatedRoadR * estimatedRoadR)
            }
            return sqrt(errorSum / samples.size).toFloat()
        }

        var bestGenotype = population[0]
        var bestError = evaluate(bestGenotype)
        val initialErr = bestError

        // GA Loop
        for (gen in 0 until generations) {
            val scored = population.map { it to evaluate(it) }.sortedBy { it.second }
            bestGenotype = scored[0].first
            bestError = scored[0].second
            
            val newPop = mutableListOf<Genotype>()
            // Elitism
            newPop.addAll(scored.take(eliteCount).map { it.first })
            
            // Crossover & Mutation
            while (newPop.size < populationSize) {
                val p1 = scored[Random.nextInt(populationSize / 2)].first // Top 50% selection
                val p2 = scored[Random.nextInt(populationSize / 2)].first
                
                // Crossover
                var childK = if (Random.nextBoolean()) p1.k else p2.k
                var childD = if (Random.nextBoolean()) p1.d else p2.d
                var childH = if (Random.nextBoolean()) p1.h else p2.h
                
                // Mutation
                if (Random.nextFloat() < mutationRate) {
                    childK += (Random.nextFloat() - 0.5f) * (maxK - minK) * 0.1f
                    childD += (Random.nextFloat() - 0.5f) * (maxD - minD) * 0.1f
                    childH += (Random.nextFloat() - 0.5f) * (maxH - minH) * 0.1f
                }
                
                // Clamp
                childK = childK.coerceIn(minK, maxK)
                childD = childD.coerceIn(minD, maxD)
                childH = childH.coerceIn(minH, maxH)
                
                newPop.add(Genotype(childK, childD, childH))
            }
            population = newPop
        }
        
        // Final Local Refinement (Hill Climbing / Gradient-Free)
        // Aggressive local search
        var currentG = bestGenotype
        var currentErr = bestError
        var stepScale = 0.05f // 5% step
        
        for (i in 0 until 50) {
            var improved = false
            // Try perturbing each dimension
            val kRange = maxK - minK
            val dRange = maxD - minD
            val hRange = maxH - minH
            
            val candidates = listOf(
                currentG.copy(k = (currentG.k + kRange * stepScale).coerceIn(minK, maxK)),
                currentG.copy(k = (currentG.k - kRange * stepScale).coerceIn(minK, maxK)),
                currentG.copy(d = (currentG.d + dRange * stepScale).coerceIn(minD, maxD)),
                currentG.copy(d = (currentG.d - dRange * stepScale).coerceIn(minD, maxD)),
                currentG.copy(h = (currentG.h + hRange * stepScale).coerceIn(minH, maxH)),
                currentG.copy(h = (currentG.h - hRange * stepScale).coerceIn(minH, maxH))
            )
            
            for (cand in candidates) {
                val err = evaluate(cand)
                if (err < currentErr) {
                    currentErr = err
                    currentG = cand
                    improved = true
                }
            }
            
            if (!improved) stepScale *= 0.5f // Reduce step size
            if (stepScale < 0.001f) break
        }
        
        val message = """
            Physical ID Found:
            Spring Rate: %.0f N/m
            Damping Ratio: %.2f
            Roll Center H: %.2f m
            RMSE: %.4f° (was %.4f°)
        """.trimIndent().format(currentG.k, currentG.d, currentG.h, currentErr, initialErr)

        return IdentificationResult(
            params = currentParams.copy(
                suspensionSpringRateNperM = currentG.k,
                suspensionDampingRatio = currentG.d,
                suspensionRollCenterHeightM = currentG.h,
                isPhysicalIdentificationDone = true
            ),
            initialError = initialErr,
            finalError = currentErr,
            iterations = generations + 50,
            message = message
        )
    }
}
