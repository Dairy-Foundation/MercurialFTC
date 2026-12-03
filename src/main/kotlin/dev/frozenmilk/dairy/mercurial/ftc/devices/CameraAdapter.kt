package dev.frozenmilk.dairy.mercurial.ftc.devices

import dev.frozenmilk.dairy.mercurial.ftc.Hardware
import dev.frozenmilk.dairy.mercurial.processes.Adapter
import dev.frozenmilk.dairy.mercurial.processes.BuildWindow
import dev.frozenmilk.dairy.mercurial.processes.Scope

/**
 * An adapter for a camera, on a host of its own, so frame processing never delays the hubs
 * or another camera.
 *
 * Open the camera (a VisionPortal, say) in [setup], poll it for new results in [step]
 * and publish them, and close it in [teardown].
 */
abstract class CameraAdapter @JvmOverloads constructor(
    name: String,
    hardware: Hardware,
    /**
     * The camera's name in the robot configuration.
     */
    @get:JvmName("cameraName")
    val cameraName: String,
    scope: Scope = BuildWindow.current().scope,
) : Adapter(name, hardware.cameraHost(cameraName), scope)
