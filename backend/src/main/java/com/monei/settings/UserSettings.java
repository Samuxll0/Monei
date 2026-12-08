package com.monei.settings;

import com.monei.common.Currency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Entidad de preferencias y configuración del usuario autenticado.
 */
@Entity
@Table(name = "user_settings")
public class UserSettings {

    public static final String DEFAULT_DATE_FORMAT = "DD/MM/YYYY";
    public static final byte DEFAULT_MONTH_START_DAY = 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "BIGINT UNSIGNED")
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true, columnDefinition = "BIGINT UNSIGNED")
    private Long userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "main_currency", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private Currency mainCurrency = Currency.COP;

    @Column(name = "date_format", nullable = false, length = 16)
    private String dateFormat = DEFAULT_DATE_FORMAT;

    @Column(name = "month_start_day", nullable = false, columnDefinition = "TINYINT")
    private byte monthStartDay = DEFAULT_MONTH_START_DAY;

    @Enumerated(EnumType.STRING)
    @Column(name = "theme", nullable = false, length = 16)
    private ThemeOption theme = ThemeOption.SYSTEM;

    @Column(name = "onboarding_completed", nullable = false)
    private boolean onboardingCompleted = false;

    @Column(name = "tutorial_completed", nullable = false)
    private boolean tutorialCompleted = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserSettings() {
    }

    public UserSettings(Long userId) {
        this.userId = userId;
        this.mainCurrency = Currency.COP;
        this.dateFormat = DEFAULT_DATE_FORMAT;
        this.monthStartDay = DEFAULT_MONTH_START_DAY;
        this.theme = ThemeOption.SYSTEM;
        this.onboardingCompleted = false;
        this.tutorialCompleted = false;
    }

    public void changeMainCurrency(Currency mainCurrency) {
        this.mainCurrency = mainCurrency;
    }

    public void changeDateFormat(String dateFormat) {
        this.dateFormat = dateFormat;
    }

    public void changeMonthStartDay(int monthStartDay) {
        this.monthStartDay = (byte) monthStartDay;
    }

    public void changeTheme(ThemeOption theme) {
        this.theme = theme;
    }

    public void changeTutorialCompleted(boolean tutorialCompleted) {
        this.tutorialCompleted = tutorialCompleted;
    }

    public void changeOnboardingCompleted(boolean onboardingCompleted) {
        this.onboardingCompleted = onboardingCompleted;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Currency getMainCurrency() {
        return mainCurrency;
    }

    public String getDateFormat() {
        return dateFormat;
    }

    public int getMonthStartDay() {
        return monthStartDay;
    }

    public ThemeOption getTheme() {
        return theme;
    }

    public boolean isOnboardingCompleted() {
        return onboardingCompleted;
    }

    public boolean isTutorialCompleted() {
        return tutorialCompleted;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
