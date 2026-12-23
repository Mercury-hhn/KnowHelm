import { translate as t } from "../i18n";

export const formatPodcastDuration = (seconds) => {
  const total = Number(seconds);
  if (!Number.isFinite(total) || total <= 0) {
    return t("podcastUtils.duration.unknown");
  }
  const min = Math.floor(total / 60);
  const sec = total % 60;
  if (min <= 0) {
    return t("podcastUtils.duration.seconds", { seconds: sec });
  }
  return sec > 0
    ? t("podcastUtils.duration.minutesSeconds", { minutes: min, seconds: sec })
    : t("podcastUtils.duration.minutes", { minutes: min });
};

const PODCAST_AUDIO_PUBLIC_PREFIX = "/files/";

export const resolvePodcastAudioUrl = (podcast) => {
  const raw = String(podcast?.audioUrl || podcast?.audio_url || "").trim();
  if (!raw) {
    return "";
  }
  try {
    const parsed = new URL(raw, "http://local.platform");
    return parsed.pathname.startsWith(PODCAST_AUDIO_PUBLIC_PREFIX) ? raw : "";
  } catch {
    return "";
  }
};

export const getPodcastStatusLabel = (status) => {
  if (status === "completed") return t("podcastUtils.status.completed");
  if (status === "processing") return t("podcastUtils.status.processing");
  if (status === "failed") return t("podcastUtils.status.failed");
  if (status === "script_only") return t("podcastUtils.status.scriptOnly");
  return status || t("podcastUtils.status.unknown");
};

export const buildPodcastDetailPayload = (detail, fallback = {}) => ({
  ...detail,
  id: detail?.id ?? fallback.id ?? null,
  title: detail?.title ?? fallback.title ?? "",
  status: detail?.status ?? fallback.status ?? "",
  audioUrl:
    detail?.audioUrl ??
    detail?.audio_url ??
    fallback.audioUrl ??
    fallback.audio_url ??
    "",
  durationSeconds:
    detail?.durationSeconds ??
    detail?.duration_seconds ??
    fallback.durationSeconds ??
    fallback.duration_seconds ??
    0,
  createdAt:
    detail?.createdAt ??
    detail?.created_at ??
    fallback.createdAt ??
    fallback.created_at ??
    null,
  script:
    detail?.script ??
    detail?.scriptPreview ??
    fallback.script ??
    fallback.scriptPreview ??
    "",
  evidence: Array.isArray(detail?.evidence)
    ? detail.evidence
    : Array.isArray(fallback?.evidence)
      ? fallback.evidence
      : [],
});

export const buildPodcastGeneratePayload = (form) => ({
  courseId: form?.courseId || null,
  sectionId: form?.sectionId || null,
  title: String(form?.title || "").trim(),
  content: String(form?.content || "").trim(),
});
