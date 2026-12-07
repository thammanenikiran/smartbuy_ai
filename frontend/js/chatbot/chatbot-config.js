/**
 * SMARTBUY AI - Chatbot & RAG Central Configuration
 * Production-ready environment parameters, API contracts, intent registries,
 * and security constants for future Spring Boot (Java 21) & FastAPI (Python) services.
 */

const CHATBOT_CONFIG = Object.freeze({
  IDENTITY: Object.freeze({
    NAME: "SmartBuy AI Assistant",
    TAGLINE: "Your personal shopping and customer support assistant.",
    ROLE: "AI-Powered Customer Support & Guided Commerce Specialist",
    VERSION: "2.0.0-rag",
    BRAND_COLOR: "#2563EB",
    SECONDARY_COLOR: "#FFFFFF",
    TEXT_COLOR: "#111827",
    ICON_PATH: "assets/images/logo-mark.svg"
  }),

  // Endpoints Registry for Spring Boot Gateway & FastAPI RAG Engine
  ENDPOINTS: Object.freeze({
    // Conversational Session Endpoints
    CONVERSATIONS: {
      CREATE: "/chat/conversations",
      LIST: "/chat/conversations",
      GET_BY_ID: (id) => `/chat/conversations/${encodeURIComponent(id)}`,
      SEND_MESSAGE: (id) => `/chat/conversations/${encodeURIComponent(id)}/messages`,
      DELETE: (id) => `/chat/conversations/${encodeURIComponent(id)}`,
      RENAME: (id) => `/chat/conversations/${encodeURIComponent(id)}/title`,
      STREAM: (id) => `/chat/conversations/${encodeURIComponent(id)}/stream`
    },

    // Response & Session Feedback
    FEEDBACK: {
      MESSAGE: "/chat/feedback",
      RATE_SESSION: (id) => `/chat/conversations/${encodeURIComponent(id)}/rate`
    },

    // Human Support Escalation
    ESCALATION: {
      CREATE_TICKET: "/support/escalations",
      TICKETS_LIST: "/support/tickets",
      TICKET_BY_ID: (id) => `/support/tickets/${encodeURIComponent(id)}`,
      AGENT_AVAILABILITY: "/support/agents/availability"
    },

    // RAG Knowledge Base Management (Admin & Retrieval)
    KNOWLEDGE_BASE: {
      DOCUMENTS: "/admin/chatbot/documents",
      DOCUMENT_BY_ID: (id) => `/admin/chatbot/documents/${encodeURIComponent(id)}`,
      REINDEX: (id) => `/admin/chatbot/documents/${encodeURIComponent(id)}/reindex`,
      SEARCH: "/admin/chatbot/documents/search",
      INGEST_STATS: "/admin/chatbot/documents/stats"
    },

    // Admin Chatbot Control & Analytics
    ADMIN: {
      ANALYTICS: "/admin/chatbot/analytics",
      CONVERSATIONS: "/admin/chatbot/conversations",
      CONVERSATION_DETAILS: (id) => `/admin/chatbot/conversations/${encodeURIComponent(id)}`,
      UPDATE_STATUS: (id) => `/admin/chatbot/conversations/${encodeURIComponent(id)}/status`,
      ASSIGN_AGENT: (id) => `/admin/chatbot/conversations/${encodeURIComponent(id)}/assign`,
      CONFIG: "/admin/chatbot/config"
    }
  }),

  // Client Security & Rate Limiting Thresholds
  LIMITS: Object.freeze({
    MAX_MESSAGE_LENGTH: 2000,
    MIN_MESSAGE_LENGTH: 1,
    MAX_ATTACHMENT_SIZE_BYTES: 5 * 1024 * 1024, // 5MB
    ALLOWED_ATTACHMENT_TYPES: ["image/png", "image/jpeg", "image/webp", "application/pdf", "text/plain"],
    MAX_RATE_PER_MINUTE: 20,
    MAX_CONVERSATIONS_LOCAL: 30
  }),

  // Local Storage Namespace Keys (Non-sensitive conversation indices only)
  STORAGE_KEYS: Object.freeze({
    ACTIVE_CONVERSATION_ID: "smartbuy_chat_active_id",
    CONVERSATIONS_INDEX: "smartbuy_chat_conversations",
    WIDGET_STATE: "smartbuy_chat_widget_state", // 'closed' | 'open' | 'minimized'
    SAVED_DRAFT: "smartbuy_chat_draft"
  }),

  // Supported E-Commerce Customer Support Workflows
  WORKFLOWS: Object.freeze({
    ORDER_ASSISTANCE: "order_assistance",
    DELIVERY_ASSISTANCE: "delivery_assistance",
    RETURN_REFUND: "return_refund",
    PAYMENT_ASSISTANCE: "payment_assistance",
    PRODUCT_ASSISTANCE: "product_assistance",
    COMPLAINT_ASSISTANCE: "complaint_assistance",
    HUMAN_ESCALATION: "human_escalation",
    KNOWLEDGE_BASE_FAQ: "knowledge_base_faq"
  }),

  // Static Quick Suggestions (UI Prompts - NOT fake business data)
  QUICK_SUGGESTIONS: [
    { label: "Where is my order?", icon: "bi-truck", workflow: "order_assistance" },
    { label: "How can I return a product?", icon: "bi-arrow-return-left", workflow: "return_refund" },
    { label: "My payment failed. What should I do?", icon: "bi-credit-card", workflow: "payment_assistance" },
    { label: "Can you help me find a product?", icon: "bi-search", workflow: "product_assistance" },
    { label: "How do I cancel my order?", icon: "bi-x-circle", workflow: "order_assistance" },
    { label: "File a complaint or issue", icon: "bi-exclamation-octagon", workflow: "complaint_assistance" }
  ]
});

window.CHATBOT_CONFIG = CHATBOT_CONFIG;
