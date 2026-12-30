package edu.neu.portfolio.review;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import edu.neu.portfolio.allocation.AllocationDtos.Holding;
import edu.neu.portfolio.product.ProductCatalog.InvestmentHorizon;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static edu.neu.portfolio.allocation.AllocationRules.normalizeText;

final class ReviewDtos {
    private ReviewDtos() {}

    record Materials(@NotBlank @Size(max = 500) String feature,
                     @NotBlank @Size(max = 500) String strategy,
                     @NotBlank @Size(max = 500) String warning,
                     @NotBlank @Size(max = 500) String manager,
                     @NotBlank @Size(max = 500) String rationale) {
        Materials {
            feature = normalizeText(feature);
            strategy = normalizeText(strategy);
            warning = normalizeText(warning);
            manager = normalizeText(manager);
            rationale = normalizeText(rationale);
        }
    }

    // Never truncate a fractional version or treat a numeric enum ordinal as an approval.
    static final class Version extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected an integer version");
            }
            return parser.getIntValue();
        }
    }

    record Submission(@Min(1) @JsonDeserialize(using = Version.class) int version,
                      @NotNull @Valid Materials materials) {}

    enum Decision {
        APPROVE, REJECT;

        @JsonCreator
        static Decision parse(String value) {
            return valueOf(value);
        }
    }

    record DecisionRequest(@Min(1) @JsonDeserialize(using = Version.class) int version,
                           @NotNull Decision decision, @Size(max = 500) String reason,
                           @Pattern(regexp = "R[1-5]") String riskLevel) {}

    record ListingRequest(@Min(1) @JsonDeserialize(using = Version.class) int version,
                          @Size(max = 500) String reason) {}

    // A missing value in a historical snapshot must remain unknown, never default to "not required".
    record Snapshot(String code, String name, String riskLevel, String strategyCode, String strategyName,
                    String featureCode, String featureName, InvestmentHorizon investmentHorizon,
                    Boolean dualRecordingRequired, Boolean caRequired, Materials materials, PublishedProducts.Terms terms,
                    List<Holding> funds, String cashWeight, String concentrationNote) {}

    record Review(String reviewer, Instant at, Decision decision, String reason, String riskLevel) {}

    record Round(int submittedVersion, String submittedBy, Instant submittedAt,
                 Snapshot snapshot, Review initial, Review finalReview) {}

    record Listing(int version, Instant listedAt, Integer syncedVersion, Instant publishedAt, Instant stoppedAt) {}

    record Event(int version, Instant at, String actor, String result, String reason) {}

    record Detail(String productId, int version, String status, List<Round> rounds, Listing listing, List<Event> events) {}

    record QueueItem(String productId, String code, String name, String riskLevel, String status,
                     int version, int submittedVersion, String submittedBy, Instant submittedAt, boolean pending) {}
}
