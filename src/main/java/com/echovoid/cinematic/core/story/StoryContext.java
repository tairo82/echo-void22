package com.echovoid.cinematic.core.story;

/** Состояние мира, доступное условиям сценария. */
public interface StoryContext {
    /** Значение сюжетного флага или null. */
    String flag(String key);
    int viewerCount();
    long dayTime();
    /** Случайное число [0;1). */
    double random();
}
