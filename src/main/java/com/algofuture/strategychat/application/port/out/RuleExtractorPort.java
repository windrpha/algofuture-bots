package com.algofuture.strategychat.application.port.out;

import com.algofuture.strategychat.domain.model.Extraction;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.Rules;

import java.util.Optional;

/** Reads the fields a trader's message mentions. Implemented with Claude. */
public interface RuleExtractorPort {

    /** False when no API key is configured: the chat then tells the trader to use the rules panel. */
    boolean available();

    /**
     * @param current  the fields already known (no defaults), so corrections and short answers make sense
     * @param language the language Claude writes doubts and the unsupported part in
     * @return empty when the call failed or the answer could not be read
     */
    Optional<Extraction> extract(Rules current, String text, Language language);
}
