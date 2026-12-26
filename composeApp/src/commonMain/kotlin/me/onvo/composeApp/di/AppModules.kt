package me.onvo.composeApp.di

import me.onvo.composeApp.features
import org.koin.core.module.Module

/**
 * Everything the app is made of. Shared repositories are bound in the file of their area next to
 * this one, so that people who work on different areas do not meet. What only one feature uses
 * stays in the `modules` of that feature.
 */
fun appModules(): List<Module> = listOf(
    coreModule,
    platformModule,
    networkModule,
    accountModule,
    socialModule,
    chatsModule,
    gamesModule,
    mediaModule,
    playModule,
    shellModule,
) + features.flatMap { it.modules }
