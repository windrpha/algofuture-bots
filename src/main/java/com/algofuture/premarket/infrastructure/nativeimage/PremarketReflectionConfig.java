package com.algofuture.premarket.infrastructure.nativeimage;

import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.NewsType;
import com.algofuture.premarket.infrastructure.rest.PremarketReportResource;
import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * Native image: Jackson reads the request body and reads/writes the {@link DayRecord} JSON of table premarket_day;
 * none of that is visible to Quarkus at build time.
 */
@RegisterForReflection(targets = {
        Instrument.class, LevelName.class, NewsType.class,
        DayRecord.class, DayRecord.Conditions.class, DayRecord.Outcome.class, DayRecord.LevelOutcome.class,
        DayRecord.Exclusion.class, DayRecord.GapType.class, DayRecord.RangeGroup.class, DayRecord.OpenPosition.class,
        DayRecord.StrengthGroup.class, DayRecord.Side.class, DayRecord.Reaction.class,
        PremarketReportResource.ReportBody.class, PremarketReportResource.NewsBody.class})
public class PremarketReflectionConfig {
}
