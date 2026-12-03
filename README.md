<a href="https://repo.dairy.foundation/#/releases/dev/frozenmilk/dairy/MercurialFTC" target="_blank">
<img src="https://repo.dairy.foundation/api/badge/latest/releases/dev/frozenmilk/dairy/MercurialFTC?color=40c14a&name=MercurialFTC" />
</a>

MercurialFTC runs [Mercurial](https://github.com/Dairy-Foundation/Mercurial) on an FTC robot:
your opmodes, gamepads, logging and hardware, as processes that talk to each other with
messages.

Start with [the introduction](./introduction.md).

Issues with the process model itself should generally be filed with the
[Mercurial repository](https://github.com/Dairy-Foundation/Mercurial); issues with opmodes,
hardware or the Pedro integration belong here.

# Installation

More details here:
https://repo.dairy.foundation/#/releases/dev/frozenmilk/dairy/MercurialFTC

groovy:
```groovy
repositories {
    maven {
        name "dairyReleases"
        url "https://repo.dairy.foundation/releases"
    }
}
```

```groovy
dependencies {
    // use the latest version from the badge above
    implementation("dev.frozenmilk.dairy:MercurialFTC:<version>")
}
```

This library will automatically supply Sloth and Mercurial.

To use the Pedro Pathing integration, also add Pedro's core library:
```groovy
dependencies {
    implementation("com.pedropathing:core:3.0.1")
}
```

Logged values and tunable values also show up on FTC Dashboard when your robot has it: add
Slothboard (FTC Dashboard with Sloth support, as the examples do) or the original FTC Dashboard
to your TeamCode as usual. MercurialFTC works without it.
