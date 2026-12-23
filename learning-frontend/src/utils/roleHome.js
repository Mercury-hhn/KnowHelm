export const resolveRoleHomePath = (auth) => {
  const role = auth?.profile?.role || "";

  if (role === "PENDING" || auth?.rolePending) {
    return "/onboarding";
  }

  if (role === "ADMIN" || auth?.isAdmin || auth?.hasRole?.("ADMIN")) {
    return "/admin/dashboard";
  }

  if (role === "TEACHER" || auth?.isTeacher || auth?.hasRole?.("TEACHER")) {
    return "/teach/overview";
  }

  return "/";
};
