from dataclasses import dataclass


@dataclass
class IndexerStats:
    spans_seen: int = 0
    embedded: int = 0
    skipped_unsampled: int = 0
    skipped_low_value: int = 0
    decode_errors: int = 0

    def snapshot(self, reduction_target: float) -> dict[str, float | int | bool]:
        reduction = 1.0 if self.spans_seen == 0 else 1.0 - (self.embedded / self.spans_seen)
        return {
            "spansSeen": self.spans_seen,
            "embedded": self.embedded,
            "skippedUnsampled": self.skipped_unsampled,
            "skippedLowValue": self.skipped_low_value,
            "decodeErrors": self.decode_errors,
            "reduction": reduction,
            "targetReduction": reduction_target,
            "targetMet": reduction >= reduction_target,
        }
