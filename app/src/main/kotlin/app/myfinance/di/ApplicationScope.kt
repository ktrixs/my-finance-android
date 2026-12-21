package app.myfinance.di

import javax.inject.Qualifier

/** A coroutine scope that lives as long as the app, for work that must finish even if a screen closes. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
