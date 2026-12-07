/**
 * SMARTBUY AI - RAG Knowledge Base Management Service
 * API client for indexing, document extraction, vector search, and ingestion analytics.
 * Connects future Spring Boot Admin gateway to Python FastAPI RAG pipeline.
 */

const KnowledgeBaseApi = {
  /**
   * Fetches paginated uploaded knowledge documents.
   * Endpoint: GET /api/v1/admin/chatbot/documents
   */
  async getDocuments(params = {}) {
    return await ApiService.get(CHATBOT_CONFIG.ENDPOINTS.KNOWLEDGE_BASE.DOCUMENTS, params);
  },

  /**
   * Ingests a new policy/spec document into the vector index pipeline.
   * Endpoint: POST /api/v1/admin/chatbot/documents
   */
  async uploadDocument(documentPayload) {
    return await ApiService.post(CHATBOT_CONFIG.ENDPOINTS.KNOWLEDGE_BASE.DOCUMENTS, documentPayload);
  },

  /**
   * Removes a document and cleans its vector embeddings from PostgreSQL / pgvector.
   * Endpoint: DELETE /api/v1/admin/chatbot/documents/{id}
   */
  async deleteDocument(documentId) {
    if (!documentId) throw new Error("Document ID is required.");
    return await ApiService.delete(CHATBOT_CONFIG.ENDPOINTS.KNOWLEDGE_BASE.DOCUMENT_BY_ID(documentId));
  },

  /**
   * Triggers a re-indexing and embedding regeneration for a specific document.
   * Endpoint: POST /api/v1/admin/chatbot/documents/{id}/reindex
   */
  async reindexDocument(documentId) {
    if (!documentId) throw new Error("Document ID is required.");
    return await ApiService.post(CHATBOT_CONFIG.ENDPOINTS.KNOWLEDGE_BASE.REINDEX(documentId));
  },

  /**
   * Tests vector semantic and keyword hybrid retrieval against the active index.
   * Endpoint: GET /api/v1/admin/chatbot/documents/search?q=...
   */
  async searchKnowledgeBase(query, limit = 5) {
    if (!query || query.trim().length === 0) return [];
    return await ApiService.get(CHATBOT_CONFIG.ENDPOINTS.KNOWLEDGE_BASE.SEARCH, { q: query.trim(), limit });
  },

  /**
   * Retrieves ingestion statistics and vector cluster coverage.
   * Endpoint: GET /api/v1/admin/chatbot/documents/stats
   */
  async getIngestStats() {
    return await ApiService.get(CHATBOT_CONFIG.ENDPOINTS.KNOWLEDGE_BASE.INGEST_STATS);
  }
};

window.KnowledgeBaseApi = KnowledgeBaseApi;
