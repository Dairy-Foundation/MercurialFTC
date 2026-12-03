# Processes and messages

This chapter explains the ideas the rest of Mercurial is built on. There's no robot code here
yet; the next chapter starts on that.

## Processes own their state

A Mercurial program is made of **processes**. A process is an object with its own state (its
fields) and its own code, and two rules:

1. **Only a process's own code touches its state.** Nothing else reads or writes its fields.
2. **Processes affect each other only by sending messages.** A message is an immutable value,
   handed from one process to another.

That's the whole model. Because each piece of state has exactly one owner, there are no locks,
no races and no "who is allowed to move the lift right now" arguments. The lift process owns the
lift; anything that wants the lift to move sends the lift a message, and the lift decides what to
do about it.

This idea comes from Erlang, a language built for systems that run many things at once and must
keep running when parts of them fail. You don't need to know Erlang to use Mercurial.

## Kinds of process

You'll mostly write two kinds of process, and use a third:

- **Reactives** run only when a message arrives for them. They handle it quickly and go back to
  waiting. Most robot code is reactive: "when a new sensor reading arrives, update the motor
  power". Many reactives share a few threads, so you can have as many as you like.
  [Chapter 2](2-reactives.md).
- **State machines** are reactives that are always in one of several **modes**, where each mode
  handles messages its own way. Subsystems are state machines. [Chapter 3](3-state-machines.md).
- **Fibers** run code top to bottom, and may wait in the middle: "drive to the basket, then wait
  until the lift is up, then score". Autos are fibers. [Chapter 6](6-sequential-programming.md).

There is a fourth kind, **adapters**, which sit between Mercurial and the outside world: the hub
link that writes your motors and reads your sensors, I2C drivers and cameras are adapters.
MercurialFTC ships the ones you need, and you'll only write one to support a new I2C device
([chapter 7](7-i2c-and-cameras.md)).

## Messages: sources, ports and sinks

Messages travel along **connections**, from a **source** to a **port**:

- A **source** is a process's output. Only its owner can publish to it. Anyone can connect it to
  a port.
- A **port** is a process's input. Only a connection can put messages into it, so nobody can
  sneak a message into a process by hand.
- Behind every port is a **sink**: the queue the messages wait in until the owner handles them.
  A process can also make sinks of its own, which other code sends to directly through the
  process's methods. That's how commands like `lift.goTo(1500)` work.

Connections are made with `scope.connect(source, port)`, usually while building a program.
Reading the connections in a program tells you exactly how information flows through the robot.

There are two kinds of source, port and sink, and the difference matters:

- **Signals** carry a value that changes over time: a pose, a power, the opmode's state. A signal
  sink keeps only the latest value, so a slow reader skips straight to the newest one, and a new
  subscriber gets the current value straight away.
- **Events** carry things that happened: a button press, a milestone, a hub reset. An event sink
  keeps every message, in order, and a new subscriber only sees events published after it joined.

If you'd be happy to miss one because a newer one arrived, it's a signal. If every one counts,
it's an event.

## Scopes

Every process belongs to a **scope**, and a scope's processes stop when it closes. MercurialFTC
gives every opmode a scope of its own: everything your program builds at init starts together,
and everything stops together when the opmode stops. You don't need to stop anything yourself.
[Chapter 9](9-lifetimes-and-failures.md) covers scopes in detail.

## Threads, and why you don't need to think about them

Mercurial runs:

- reactives and state machines on a few shared threads (a turn each, then the next process),
- each fiber on a thread of its own while it runs,
- the hub link for each USB device (a Control Hub, and any Expansion Hub on its RS485 cable) on a
  thread of its own,
- the I2C devices of each USB device on another thread, and each camera on another,

so slow I2C reads never delay your motors, and a busy camera never delays anything else.

You don't need to manage any of this. Because each process only touches its own state, and only
from its own code, it doesn't matter which thread that code runs on. Methods that other code
calls (like `lift.goTo(1500)`) are written to be safe from any thread, and the next chapters show
how.
