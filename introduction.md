Thanks for trying Mercurial.

Mercurial is a concurrency and control flow library for FTC, and an alternative to command
based. Concurrency and control flow libraries make it easy to run separate parts of your robot
code at the same time (concurrency), and to have those parts influence each other, so you can
control the robot in a dynamic way (control flow). Libraries like Mercurial make complex teleop
and autonomous programs easier to write and to keep working.

In Mercurial, your robot is a set of small processes. Each one owns its own state, and they
only affect each other by sending messages. A subsystem is a process; so is a sensor, a driver
input, and an autonomous routine.

If you have worked with command based before, you might want to start by reading
[the design philosophy](philosophy.md). It explores the issues I have with command based, and
how Mercurial was designed to work around them. If you haven't, skip it for now.

# The guide

Read these in order. Each chapter has a matching tutorial opmode, in
[Kotlin](KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/tutorials) and
[Java](JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/tutorials), that you can run.

1. [Processes and messages](docs/1-processes.md): the model everything else is built on.
2. [Reactives](docs/2-reactives.md): processes that react to messages. Most of your code.
3. [State machines](docs/3-state-machines.md): reactives with modes. How subsystems are written.
4. [Opmodes](docs/4-opmodes.md): registering programs, gamepads, logging, and the opmode's life.
5. [Hardware](docs/5-hardware.md): motors, servos and sensors on your hubs.
6. [Sequential programming](docs/6-sequential-programming.md): fibers, for code that waits, like autos.
7. [I2C devices and cameras](docs/7-i2c-and-cameras.md): odometry, IMUs, your own I2C drivers, and vision.
8. [Pedro Pathing](docs/8-pedro.md): Pedro's drivetrains and localizers, and writing your own follower.
9. [Lifetimes and failures](docs/9-lifetimes-and-failures.md): scopes, what happens when things go wrong, and timing.
10. [Logging, tunable values and diagnostics](docs/10-logging-and-tunables.md): what you can log and where it goes, FTC Dashboard, values to tune, and warnings about slow code.

Once you've read up to chapter 6, take a look at the example robot, in
[Kotlin](KotlinExamples/src/main/kotlin/org/firstinspires/ftc/teamcode/examplerobot) or
[Java](JavaExamples/src/main/java/org/firstinspires/ftc/teamcode/examplerobot). It puts all of
this together: a drivetrain, a shooter, an intake and a sensor, wired together in a robot class,
with a teleop and an auto that hands over to it.
