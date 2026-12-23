import { inject } from "vue";

export const teachContextKey = Symbol("teachContext");

export const useTeachContext = () => {
  const context = inject(teachContextKey, null);
  if (!context) {
    throw new Error("useTeachContext must be used within the teacher console");
  }
  return context;
};
