/**
 * SmartBuy AI - Chatbot Session & History Module
 * Local session storage, thread lifecycle, and search for multi-turn customer conversations.
 */

const ChatbotHistory = (function () {
  'use strict';

  const STORAGE_SESSIONS_KEY = (window.CHATBOT_CONFIG && window.CHATBOT_CONFIG.STORAGE_KEYS && window.CHATBOT_CONFIG.STORAGE_KEYS.SESSIONS) || 'smartbuy_chatbot_sessions';
  const STORAGE_ACTIVE_ID_KEY = (window.CHATBOT_CONFIG && window.CHATBOT_CONFIG.STORAGE_KEYS && window.CHATBOT_CONFIG.STORAGE_KEYS.ACTIVE_CONV_ID) || 'smartbuy_chatbot_active_id';

  /**
   * Generate RFC4122 v4 UUID or secure fallback
   * @returns {string}
   */
  function generateUUID() {
    if (typeof crypto !== 'undefined' && crypto.randomUUID) {
      return crypto.randomUUID();
    }
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) {
      const r = (Math.random() * 16) | 0;
      const v = c === 'x' ? r : (r & 0x3) | 0x8;
      return v.toString(16);
    });
  }

  /**
   * Read all sessions from storage
   * @returns {Array<Object>}
   */
  function getAllSessions() {
    try {
      const raw = localStorage.getItem(STORAGE_SESSIONS_KEY);
      if (!raw) return [];
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed)) {
        return parsed.sort((a, b) => new Date(b.updatedAt || 0) - new Date(a.updatedAt || 0));
      }
      return [];
    } catch (e) {
      console.warn('ChatbotHistory: Failed to parse sessions from localStorage', e);
      return [];
    }
  }

  /**
   * Save all sessions to storage
   * @param {Array<Object>} sessions
   */
  function saveAllSessions(sessions) {
    try {
      localStorage.setItem(STORAGE_SESSIONS_KEY, JSON.stringify(sessions));
    } catch (e) {
      console.error('ChatbotHistory: Failed to persist sessions to localStorage', e);
    }
  }

  /**
   * Get active conversation ID
   * @returns {string|null}
   */
  function getActiveSessionId() {
    return localStorage.getItem(STORAGE_ACTIVE_ID_KEY) || null;
  }

  /**
   * Set active conversation ID
   * @param {string} id
   */
  function setActiveSessionId(id) {
    if (id) {
      localStorage.setItem(STORAGE_ACTIVE_ID_KEY, id);
    } else {
      localStorage.removeItem(STORAGE_ACTIVE_ID_KEY);
    }
  }

  /**
   * Get active conversation object (or create one if none exists)
   * @returns {Object}
   */
  function getCurrentSession() {
    const sessions = getAllSessions();
    const activeId = getActiveSessionId();
    if (activeId) {
      const found = sessions.find(s => s.id === activeId);
      if (found) return found;
    }

    if (sessions.length > 0) {
      setActiveSessionId(sessions[0].id);
      return sessions[0];
    }

    // Otherwise create initial session
    return createNewSession('New Conversation');
  }

  /**
   * Create a new conversation session
   * @param {string} [title='New Conversation']
   * @returns {Object}
   */
  function createNewSession(title = 'New Conversation') {
    const sessions = getAllSessions();
    const now = new Date().toISOString();
    const newSession = {
      id: generateUUID(),
      title: title,
      createdAt: now,
      updatedAt: now,
      status: 'active', // active, escalated, resolved, closed
      messages: []
    };

    sessions.unshift(newSession);
    saveAllSessions(sessions);
    setActiveSessionId(newSession.id);
    return newSession;
  }

  /**
   * Add a message to the active session
   * @param {Object} message - { sender: 'user'|'assistant'|'system', text: string, attachments?: Array, citations?: Array, workflow?: Object }
   * @returns {Object} the added message with generated id and timestamp
   */
  function addMessage(message) {
    const sessions = getAllSessions();
    const activeId = getActiveSessionId();
    let session = sessions.find(s => s.id === activeId);

    if (!session) {
      session = createNewSession();
      sessions.unshift(session);
    }

    const now = new Date().toISOString();
    const fullMessage = {
      id: message.id || generateUUID(),
      sender: message.sender || 'user',
      text: message.text || '',
      timestamp: message.timestamp || now,
      attachments: message.attachments || [],
      citations: message.citations || [],
      workflow: message.workflow || null,
      feedback: message.feedback || null, // 'helpful' | 'unhelpful' | null
      status: message.status || 'sent' // 'sending' | 'sent' | 'error'
    };

    session.messages.push(fullMessage);
    session.updatedAt = now;

    // Auto-derive a concise session title from first user message if still default
    if (session.title === 'New Conversation' && fullMessage.sender === 'user' && fullMessage.text.trim()) {
      const cleanSnippet = fullMessage.text.trim().substring(0, 36);
      session.title = cleanSnippet.length >= 36 ? cleanSnippet + '...' : cleanSnippet;
    }

    saveAllSessions(sessions);
    return fullMessage;
  }

  /**
   * Update a specific message inside the active session
   * @param {string} messageId
   * @param {Object} patch
   * @returns {boolean}
   */
  function updateMessage(messageId, patch) {
    const sessions = getAllSessions();
    const activeId = getActiveSessionId();
    const session = sessions.find(s => s.id === activeId);
    if (!session) return false;

    const msg = session.messages.find(m => m.id === messageId);
    if (!msg) return false;

    Object.assign(msg, patch);
    session.updatedAt = new Date().toISOString();
    saveAllSessions(sessions);
    return true;
  }

  /**
   * Rename a conversation session
   * @param {string} sessionId
   * @param {string} newTitle
   * @returns {boolean}
   */
  function renameSession(sessionId, newTitle) {
    if (!newTitle || !newTitle.trim()) return false;
    const sessions = getAllSessions();
    const session = sessions.find(s => s.id === sessionId);
    if (!session) return false;

    session.title = newTitle.trim();
    session.updatedAt = new Date().toISOString();
    saveAllSessions(sessions);
    return true;
  }

  /**
   * Delete a session
   * @param {string} sessionId
   * @returns {boolean}
   */
  function deleteSession(sessionId) {
    let sessions = getAllSessions();
    const prevLength = sessions.length;
    sessions = sessions.filter(s => s.id !== sessionId);

    if (sessions.length === prevLength) return false;

    saveAllSessions(sessions);

    // If deleted session was active, switch to first remaining or create new
    if (getActiveSessionId() === sessionId) {
      if (sessions.length > 0) {
        setActiveSessionId(sessions[0].id);
      } else {
        createNewSession('New Conversation');
      }
    }
    return true;
  }

  /**
   * Search across all stored conversations
   * @param {string} query
   * @returns {Array<Object>}
   */
  function searchSessions(query) {
    if (!query || !query.trim()) return getAllSessions();
    const q = query.toLowerCase().trim();
    const sessions = getAllSessions();

    return sessions.filter(s => {
      if (s.title && s.title.toLowerCase().includes(q)) return true;
      if (s.messages && s.messages.some(m => m.text && m.text.toLowerCase().includes(q))) return true;
      return false;
    });
  }

  /**
   * Clear all sessions completely
   */
  function clearAll() {
    localStorage.removeItem(STORAGE_SESSIONS_KEY);
    localStorage.removeItem(STORAGE_ACTIVE_ID_KEY);
  }

  return {
    getAllSessions: getAllSessions,
    getActiveSessionId: getActiveSessionId,
    setActiveSessionId: setActiveSessionId,
    getCurrentSession: getCurrentSession,
    createNewSession: createNewSession,
    addMessage: addMessage,
    updateMessage: updateMessage,
    renameSession: renameSession,
    deleteSession: deleteSession,
    searchSessions: searchSessions,
    clearAll: clearAll
  };
})();

if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChatbotHistory;
}
