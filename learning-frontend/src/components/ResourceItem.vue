<template>
  <div class="res-item">
    <div class="res-item__head">
      <div class="res-item__icon" :class="typeClass">
        <span>{{ shortLabel }}</span>
      </div>
      <div>
        <h4>{{ resource.name || displayName }}</h4>
        <p class="text-muted">
          {{
            resource.type?.toUpperCase?.() ||
            t("sharedComponents.resourceItem.fallbackType")
          }}
        </p>
      </div>
      <el-button
        :size="tableActionSize"
        type="primary"
        plain
        round
        @click.stop="open"
        >{{ t("sharedComponents.resourceItem.open") }}</el-button
      >
    </div>
    <p class="link" :title="resource.url">{{ resource.url }}</p>
    <video v-if="isVideo" controls :src="mediaUrl" class="preview"></video>
  </div>
</template>

<script setup>
import { computed, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import useEpSize from "../hooks/useEpSize";
import {
  loadProtectedAsset,
  openProtectedAsset,
} from "../utils/protectedAsset";
import notify from "../utils/notify";

const props = defineProps({
  resource: { type: Object, required: true },
});
const { t } = useI18n();
const mediaUrl = ref("");
const loadMedia = async (value, _previous, onCleanup) => {
  let active = true;
  let revoke = () => {};
  onCleanup(() => {
    active = false;
    revoke();
  });
  mediaUrl.value = "";
  if (!value) return;
  try {
    const asset = await loadProtectedAsset(value);
    if (!active) {
      asset.revoke();
      return;
    }
    mediaUrl.value = asset.url;
    revoke = asset.revoke;
  } catch {
    if (active) mediaUrl.value = "";
  }
};
watch(
  () => (props.resource.type === "video" ? props.resource.url : ""),
  loadMedia,
  { immediate: true },
);

const label = computed(() => {
  const map = {
    video: t("sharedComponents.resourceItem.types.video"),
    pdf: "PDF",
    docx: t("sharedComponents.resourceItem.types.docx"),
    audio: t("sharedComponents.resourceItem.types.audio"),
  };
  return (
    map[props.resource.type] ||
    props.resource.type ||
    t("sharedComponents.resourceItem.fallbackType")
  );
});

const shortLabel = computed(() => label.value.slice(0, 1));

const displayName = computed(
  () =>
    props.resource.title ||
    props.resource.name ||
    props.resource.url?.split("/")?.pop() ||
    t("sharedComponents.resourceItem.untitled"),
);

const isVideo = computed(
  () => props.resource.type === "video" && props.resource.url,
);

const open = async () => {
  try {
    await openProtectedAsset(props.resource.url);
  } catch {
    notify.error(t("sharedComponents.resourceItem.openFailed"));
  }
};

const typeClass = computed(() => `type-${props.resource.type || "default"}`);

const { tableActionSize } = useEpSize();
</script>

<style scoped>
.res-item {
  padding: 1.25rem;
  border-radius: 16px;
  background: var(--surface-1);
  box-shadow: var(--shadow-soft);
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.res-item__head {
  display: grid;
  grid-template-columns: auto 1fr auto;
  gap: 1rem;
  align-items: center;
}

.res-item__head h4 {
  margin: 0;
  font-size: 1rem;
}

.link {
  margin: 0;
  font-size: 0.85rem;
  color: var(--color-muted);
  word-break: break-all;
}

.preview {
  width: 100%;
  border-radius: 12px;
  max-height: 200px;
  object-fit: cover;
  box-shadow: var(--shadow-soft);
}

.res-item__icon {
  width: 48px;
  height: 48px;
  border-radius: 14px;
  display: grid;
  place-items: center;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(
    135deg,
    var(--color-primary),
    var(--color-secondary)
  );
}

.type-video {
  background: linear-gradient(135deg, #ff6b6b, #f65d9a);
}

.type-pdf {
  background: linear-gradient(135deg, #ff8f61, #fd5d5d);
}

.type-docx {
  background: linear-gradient(135deg, #3a86ff, #6a4cfe);
}

.type-audio {
  background: linear-gradient(135deg, #00c6ff, #0072ff);
}
</style>
