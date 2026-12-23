<template>
  <nav class="shell-nav" :class="{ 'is-collapsed': collapsed }" :aria-label="t('layout.header.openNav')">
    <div
      v-for="section in sections"
      :key="section.key"
      class="shell-nav__group"
    >
      <p v-if="!collapsed" class="shell-nav__label">{{ section.label }}</p>
      <ul class="shell-nav__list" role="menu">
        <li
          v-for="item in section.items"
          :key="item.path"
          class="shell-nav__item"
          role="none"
        >
          <RouterLink
            :to="item.path"
            role="menuitem"
            class="shell-nav__link"
            :class="{ 'is-active': selectedPath === item.path }"
            :title="collapsed ? item.label : undefined"
            :aria-current="selectedPath === item.path ? 'page' : undefined"
            @click="$emit('navigate')"
          >
            <component
              :is="iconFor(item.path)"
              :size="16"
              class="shell-nav__icon"
              aria-hidden="true"
            />
            <span v-if="!collapsed" class="shell-nav__text">{{ item.label }}</span>
          </RouterLink>
        </li>
      </ul>
    </div>
  </nav>
</template>

<script setup>
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import {
  Award,
  BarChart3,
  Bell,
  BookOpen,
  Calendar,
  ClipboardCheck,
  Compass,
  FileText,
  GitBranch,
  GraduationCap,
  Layers,
  LayoutDashboard,
  MessageSquare,
  Podcast,
  RotateCcw,
  Settings,
  ShieldCheck,
  Sparkles,
  User,
  Users,
} from "lucide-vue-next";

defineProps({
  sections: { type: Array, required: true },
  selectedPath: { type: String, default: undefined },
  collapsed: { type: Boolean, default: false },
});

defineEmits(["navigate"]);
const { t } = useI18n();

const iconFor = (path = "") => {
  if (path === "/" || path === "/teach/overview" || path === "/admin/dashboard") {
    return LayoutDashboard;
  }
  if (path.includes("courses")) return BookOpen;
  if (path.includes("assignments")) return ClipboardCheck;
  if (path.includes("peer-reviews")) return Users;
  if (path.includes("learning-path")) return GitBranch;
  if (path.includes("calendar")) return Calendar;
  if (path.includes("assistant")) return Sparkles;
  if (path.includes("wrong-questions")) return RotateCcw;
  if (path.includes("podcasts")) return Podcast;
  if (path.includes("achievements")) return Award;
  if (path.includes("notices") || path.includes("activity")) return Bell;
  if (path.includes("messages")) return MessageSquare;
  if (path.includes("analytics")) return BarChart3;
  if (path.includes("users") || path.includes("students")) return GraduationCap;
  if (path.includes("settings")) return Settings;
  if (path.includes("logs") || path.includes("audit")) return ShieldCheck;
  if (path.includes("quiz") || path.includes("questions")) return FileText;
  if (path.includes("resources")) return Layers;
  if (path.includes("me") || path.includes("profile")) return User;
  return Compass;
};
</script>
