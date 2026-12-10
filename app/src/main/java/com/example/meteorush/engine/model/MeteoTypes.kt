package com.example.meteorush.engine.model

enum class MeteoType {
    AIR,
    FIRE,
    WATER,
    SOIL,
    IRON,
    ZAP,
    HERB,
    ZOO,
    GLOW,
    DARK,
    BURNT;

    val isElement: Boolean
        get() = this != BURNT
}

enum class PhysicsMode {
    STANDARD,
    INSTANT_CLEAR,
    CONSTANT_VELOCITY,
    FIXED_DURATION_RISE,
    ZERO_FIRST_IGNITION
}

enum class TimeAccelBehavior {
    NORMAL,
    SLOW_STACK_FALL,
    FAST_STACK_FALL
}

enum class BlockState {
    FALLING,
    GROUNDED,
    IN_STACK,
    FLICKED
}

enum class GameMode {
    STORY,
    ENDLESS
}

enum class GamePhase {
    STAGE_INTRO,
    PLAYING,
    PAUSED,
    STAGE_CLEAR,
    NOVA_OVER
}
