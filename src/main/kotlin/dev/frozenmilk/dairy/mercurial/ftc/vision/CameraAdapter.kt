package dev.frozenmilk.dairy.mercurial.ftc.vision

import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * An adapter for a camera, on a host of its own, so frame processing never delays the hubs
 * or another camera.
 *
 * [VisionCamera] (a webcam running VisionPortal pipelines) and [LimelightCamera] are built on it.
 * Subclass [VisionCamera] for your own pipelines.
 */
abstract class CameraAdapter @JvmOverloads internal constructor(
    name: String,
    hardware: Hardware,
    /**
     * The camera's name in the robot configuration.
     */
    @get:JvmName("cameraName")
    val cameraName: String,
    scope: Scope = BuildWindow.current().scope,
) : Adapter(name, hardware.cameraHost(cameraName), scope)
