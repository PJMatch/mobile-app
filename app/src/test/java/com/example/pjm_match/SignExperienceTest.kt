package com.example.pjm_match

import org.junit.Assert.assertEquals
import org.junit.Test

class SignExperienceTest {
    @Test
    fun firstSuccessfulAttemptAwardsFifteenXp() {
        assertEquals(15, SignExperience.reward(0))
    }

    @Test
    fun failuresReduceRewardBeforeRounding() {
        assertEquals(14, SignExperience.reward(1))
        assertEquals(12, SignExperience.reward(2))
        assertEquals(11, SignExperience.reward(3))
    }

    @Test
    fun manyFailuresNeverProduceNegativeXp() {
        assertEquals(0, SignExperience.reward(100))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeFailureCountIsRejected() {
        SignExperience.reward(-1)
    }
}
