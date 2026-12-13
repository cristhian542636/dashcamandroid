package dev.localdashcam

import android.app.Application

/**
 * Punto de entrada de la app. Más adelante actúa como contenedor de dependencias
 * manual (base de datos, ajustes, repositorios) para no necesitar un framework de DI.
 */
class DashcamApp : Application()
