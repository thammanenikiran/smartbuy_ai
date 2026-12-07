/**
 * SMARTBUY AI - Chatbot API Client Service
 * Connects strictly to Spring Boot /api/chatbot/* endpoints.
 */

const ChatbotApi = {
  async checkHealth() {
    try {
      const res = await ApiService.get(API_CONFIG.ENDPOINTS.HEALTH.APP, {}, { skipAuth: true });
      return Boolean(res && res.status === "RUNNING");
    } catch {
      return false;
    }
  },

  async sendMessage(conversationId, messageText) {
    if (!messageText || !messageText.trim()) {
      throw new Error("Message content cannot be empty.");
    }
    const payload = {
      conversationId: conversationId && /^\d+$/.test(String(conversationId)) ? Number(conversationId) : null,
      message: messageText.trim()
    };
    return await ApiService.post(API_CONFIG.ENDPOINTS.CHATBOT.MESSAGE, payload);
  },

  async getConversations(page = 0, size = 10) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.CHATBOT.CONVERSATIONS, {
      page,
      size,
      sort: "createdAt,desc"
    });
    return ApiService.normalizePage(res);
  },

  async getConversation(conversationId) {
    if (!conversationId) throw new Error("Conversation ID is required.");
    return await ApiService.get(API_CONFIG.ENDPOINTS.CHATBOT.CONVERSATION_BY_ID(conversationId));
  }
};

window.ChatbotApi = ChatbotApi;
