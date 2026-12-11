package com.algofuture.premarket.domain.model;

/** Price levels known before 09:30; the label is what the report shows. */
public enum LevelName {
    BEFORE_NY_HIGH("Pre-New York high"),
    BEFORE_NY_LOW("Pre-New York low"),
    ASIA_HIGH("Asia high"),
    ASIA_LOW("Asia low"),
    LONDON_HIGH("London high"),
    LONDON_LOW("London low"),
    PREMARKET_HIGH("Premarket high"),
    PREMARKET_LOW("Premarket low"),
    PREVIOUS_DAY_HIGH("Previous day high"),
    PREVIOUS_DAY_LOW("Previous day low"),
    PREVIOUS_DAY_CLOSE("Previous day close"),
    WEEK_HIGH("Week high"),
    WEEK_LOW("Week low"),
    PREVIOUS_WEEK_HIGH("Previous week high"),
    PREVIOUS_WEEK_LOW("Previous week low"),
    MONTH_HIGH("Month high"),
    MONTH_LOW("Month low"),
    PREVIOUS_MONTH_HIGH("Previous month high"),
    PREVIOUS_MONTH_LOW("Previous month low");

    private final String label;

    LevelName(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
