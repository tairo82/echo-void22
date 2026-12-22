package com.echovoid.cinematic.core.model;

/** Дорожки монтажной шкалы. */
public enum Track {
    CAMERA("Камера", 0xFF8B5CF6), ACTOR("Персонажи", 0xFF22D3EE), ANIMATION("Анимации", 0xFF2DD4BF),
    SOUND("Звуки", 0xFFF59E0B), MUSIC("Музыка", 0xFFEC4899), TEXT("Текст", 0xFFE5E7EB),
    PARTICLE("Частицы", 0xFFA3E635), LIGHT("Свет", 0xFFFDE047), WEATHER("Погода", 0xFF60A5FA),
    TRANSITION("Переходы", 0xFF9CA3AF), EFFECT("Эффекты", 0xFFC084FC), LOGIC("Логика", 0xFFF87171);

    public final String title;
    public final int color;

    Track(String title, int color) {
        this.title = title;
        this.color = color;
    }
}
