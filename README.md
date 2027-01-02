# kaly2
## A total refactor of the "kaly" FastSLAM &amp; Navigation project.

### Introduction
This project will enable simultaneous localization, mapping and navigation, for a robot I have built. It is intended to be run on the robot, an Android device, or a full-fleged server providing simulations to web-based clients. The code is mostly written in Kotlin.

Development is in-progress.

You can explore its currently exposed functionality [on my website](http://www.joelathiessen.ca)

#### Completed:
- FastSLAM localization (algorithm & unit tests)
- control and live updates over gRPC, see `core/src/main/proto/SessionService.proto`
- Persistent obstacle map using mostly the Exposed ORM, with H2/MySQL (impl. & unit tests)
- low-level object avoidance (algorithm & unit tests)
- Split-and-Merge feature detection (algorithm & unit tests)
- Linear RRT\* global planner (algorithm & some unit tests)

#### Todo:
  - write a super simple IC2 "driver" for a laser distance sensor
  - incorporate a high-level obstacle avoidance algorithm such as the S-RRT\* implementation I wrote
  - do more sophisticated data association (e.g. MHT, JCBB, PDAF)
  - implement a high-level "goal decider"

### Running & Testing
Builds use [Bazel](https://bazel.build) through [Bazelisk](https://github.com/bazelbuild/bazelisk), which downloads the right Bazel version and JDKs.

To run as a webserver:
```
bazel run //core:server
```

Every robot starts with the same random seed, so every simulated robot drives the same way. To see another run, start the server with another seed:
```
bazel run //core:server -- --jvm_flag=-Dkaly2.seed=<seed>
```

Every robot's run is saved in the database. To replay a real robot's run step for step, stop the server and use the same version of the code, with the robot's number, which is also printed when it's made:
```
bazel run //core:replay -- <number>
```
Replay it before starting the server again, because that clears the database.

To run the JUnit tests and check the code style with ktlint:
```
bazel test //...
```
Each test has a size. Small ones only use memory, medium ones may also use a database, threads and other programs on your computer, and large ones an emulator. To only run the small ones:
```
bazel test //... --test_size_filters=small
```
Each test class has its own target. To run one of them:
```
bazel test //core/src/test/kotlin/ca/joelathiessen/kaly2/core/tests/pc/unit/planner:LapGoalsTest
```

To fix the code style:
```
bazel run --config=format //:ktlint -- -F 'checks/**/*.kt' 'core/**/*.kt' 'desktop/**/*.kt' 'ev3/**/*.kt'
```

To copy the EV3 program to a brick running leJOS with Java 8, and start it (leave out `-r` to only copy it):
```
bazel run //ev3:deploy -- -r -n <the brick's IP address>
```

To build the Android app as `bazel-bin/app/kaly2.apk`, first install the Android SDK and set `ANDROID_HOME` to it. On a Mac, `brew install --cask android-commandlinetools` gets Google's tools for that, then:
```
android --sdk=$ANDROID_HOME sdk install "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
bazel build //app:kaly2
```

To run the app's tests, which need the same SDK but no phone:
```
bazel test //app:tests
```

To build the Docker image and load it into Docker as `kaly2:local`:
```
bazel run //core:image_load
```

To run the simulation in a desktop window on a Mac or Linux, with the website's controls (close the webserver first, they share a database):
```
bazel run //desktop
```

The algorithms also have their own demos, such as `bazel run //core:FastSLAMDemo`.
