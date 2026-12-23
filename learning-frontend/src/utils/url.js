import { API_BASE } from "../api/http";

const API_ORIGIN = API_BASE.replace(/\/+$/, "");

const isAbsoluteUrl = (value) => /^https?:\/\//i.test(value);
const isProtocolRelative = (value) => /^\/\//.test(value);

export const resolveAssetUrl = (value) => {
  if (!value) {
    return "";
  }
  if (isAbsoluteUrl(value)) {
    return value;
  }
  if (isProtocolRelative(value)) {
    return `${window.location.protocol}${value}`;
  }
  if (value.startsWith("/")) {
    return `${API_ORIGIN}${value}`;
  }
  return `${API_ORIGIN}/${value}`;
};

export default resolveAssetUrl;
