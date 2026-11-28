# RIFE for Android

The engine sources and Vulkan shaders come from [rife-ncnn-vulkan](https://github.com/nihui/rife-ncnn-vulkan/tree/a7532fc3f9f8f008cd6eecd6f2ffe2a9698e0cf7) under the accompanying MIT license. The [Practical-RIFE 4.25](https://github.com/hzwer/Practical-RIFE) weights are distributed under its MIT license, in the ncnn conversion from [Video2X](https://github.com/k4yt3x/video2x/tree/7db9c18d6278bbad9c3eda0e4e4ae210f9a688eb/models/rife/rife-v4.25). The build pins these weights and the official ncnn Android Vulkan package in [rife.gradle](../../../../../rife.gradle).

The export models are Practical-RIFE 4.25, 4.25 Lite and 4.26 from the same Video2X revision. Their input dimensions are padded to multiples of 64, 128 and 64 respectively. The custom Warp layer uses the pack1 and pack4 Vulkan paths supported by pinned ncnn.
