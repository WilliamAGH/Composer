package com.composerai.api.adapters.in.web;

import com.composerai.api.domain.model.ReasoningEffortLevel;
import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;

/** Projects the framework-free reasoning vocabulary onto Composer's JSON boundary. */
@JacksonComponent
public final class ReasoningEffortLevelJsonProjection {

    private ReasoningEffortLevelJsonProjection() {}

    public static final class Serializer extends ValueSerializer<ReasoningEffortLevel> {

        @Override
        public void serialize(
                ReasoningEffortLevel reasoningEffort,
                JsonGenerator jsonGenerator,
                SerializationContext serializationContext) {
            jsonGenerator.writeString(reasoningEffort.externalName());
        }
    }

    public static final class Deserializer extends ValueDeserializer<ReasoningEffortLevel> {

        @Override
        public ReasoningEffortLevel deserialize(JsonParser jsonParser, DeserializationContext deserializationContext) {
            String effortName = jsonParser.getValueAsString();
            if (effortName == null) {
                return (ReasoningEffortLevel)
                        deserializationContext.handleUnexpectedToken(ReasoningEffortLevel.class, jsonParser);
            }
            try {
                return ReasoningEffortLevel.parse(effortName);
            } catch (IllegalArgumentException invalidEffort) {
                return (ReasoningEffortLevel) deserializationContext.handleWeirdStringValue(
                        ReasoningEffortLevel.class, effortName, invalidEffort.getMessage());
            }
        }
    }
}
