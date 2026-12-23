export const normalizeKnowledgeGraphExtractionResult = (payload = {}) => ({
  entities: Array.isArray(payload?.entities) ? payload.entities : [],
  relations: Array.isArray(payload?.relations) ? payload.relations : [],
  mock: payload?.mock === true,
  message: payload?.message || "",
  extractionToken:
    typeof payload?.extractionToken === "string"
      ? payload.extractionToken.trim()
      : "",
});

export const canPreviewKnowledgeGraphExtraction = (payload = {}) => {
  const result = normalizeKnowledgeGraphExtractionResult(payload);
  return !result.mock && result.entities.length > 0 && !!result.extractionToken;
};

export const canSaveKnowledgeGraphExtraction = (payload = {}) => {
  const result = normalizeKnowledgeGraphExtractionResult(payload);
  return !result.mock && result.entities.length > 0 && !!result.extractionToken;
};

export const buildKnowledgeGraphSavePayload = ({
  courseId,
  entities = [],
  relations = [],
  mock = false,
  extractionToken = "",
  sectionId = null,
  resourceId = null,
} = {}) => ({
  courseId,
  entities: Array.isArray(entities) ? entities : [],
  relations: Array.isArray(relations) ? relations : [],
  mock: mock === true,
  extractionToken:
    typeof extractionToken === "string" ? extractionToken.trim() : "",
  sectionId: sectionId || null,
  resourceId: resourceId || null,
});
