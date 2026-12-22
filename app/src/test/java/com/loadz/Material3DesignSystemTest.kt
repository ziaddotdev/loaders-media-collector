package com.loadz

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersWindowSizeClass
import com.loadz.ui.components.loadersExpandEnter
import com.loadz.ui.components.loadersShrinkExit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class Material3DesignSystemTest {

  @Test
  fun `classifyWidthDp maps compact medium and expanded breakpoints`() {
    assertEquals(LoadersWindowSizeClass.COMPACT, LoadersAdaptiveSpecs.classifyWidthDp(360f))
    assertEquals(LoadersWindowSizeClass.COMPACT, LoadersAdaptiveSpecs.classifyWidthDp(599.9f))
    assertEquals(LoadersWindowSizeClass.MEDIUM, LoadersAdaptiveSpecs.classifyWidthDp(600f))
    assertEquals(LoadersWindowSizeClass.MEDIUM, LoadersAdaptiveSpecs.classifyWidthDp(839.9f))
    assertEquals(LoadersWindowSizeClass.EXPANDED, LoadersAdaptiveSpecs.classifyWidthDp(840f))
    assertEquals(LoadersWindowSizeClass.EXPANDED, LoadersAdaptiveSpecs.classifyWidthDp(1200f))
  }

  @Test
  fun `loadersExpandEnter and loadersShrinkExit disable transitions when reduceMotion is true`() {
    assertEquals(EnterTransition.None, loadersExpandEnter(reduceMotion = true))
    assertEquals(ExitTransition.None, loadersShrinkExit(reduceMotion = true))
    assertNotEquals(EnterTransition.None, loadersExpandEnter(reduceMotion = false))
    assertNotEquals(ExitTransition.None, loadersShrinkExit(reduceMotion = false))
  }
}
