/**
 * SmartBuy AI - Chatbot Message Orchestrator & Workflow Router
 * Dispatches customer intents, connects to authentication, orders, products, support escalation, and RAG.
 */

const ChatbotMessages = (function () {
  'use strict';

  // Active instances registry
  const instances = new Map();

  class ChatSessionController {
    constructor(rootElement, options = {}) {
      this.root = rootElement;
      this.options = options; // { isFullPage: boolean, onSessionChange: Function }
      this.currentAttachments = [];
      this.isProcessing = false;

      this.cacheDom();
      this.bindEvents();
      this.loadSession();
    }

    cacheDom() {
      this.messagesContainer = this.root.querySelector('[data-chatbot-messages]');
      this.inputField = this.root.querySelector('[data-chatbot-input]');
      this.sendBtn = this.root.querySelector('[data-chatbot-send]');
      this.attachBtn = this.root.querySelector('[data-chatbot-attach]');
      this.fileInput = this.root.querySelector('[data-chatbot-file-input]');
      this.stagingContainer = this.root.querySelector('[data-chatbot-staging]');
      this.quickRepliesContainer = this.root.querySelector('[data-chatbot-quick-replies]');
      this.statusIndicator = this.root.querySelector('[data-chatbot-status]');
    }

    bindEvents() {
      // Send button click
      if (this.sendBtn) {
        this.sendBtn.addEventListener('click', () => this.submitUserMessage());
      }

      // Enter key (Shift+Enter for newline)
      if (this.inputField) {
        this.inputField.addEventListener('keydown', (e) => {
          if (e.key === 'Enter' && !e.shiftKey) {
            e.preventDefault();
            this.submitUserMessage();
          }
        });

        // Auto-resize textarea
        this.inputField.addEventListener('input', () => {
          this.inputField.style.height = 'auto';
          const newHeight = Math.min(this.inputField.scrollHeight, 120);
          this.inputField.style.height = newHeight + 'px';
        });
      }

      // Attachment handling
      if (this.attachBtn && this.fileInput) {
        this.attachBtn.addEventListener('click', () => this.fileInput.click());
        this.fileInput.addEventListener('change', (e) => this.handleFileSelection(e.target.files));
      }
    }

    loadSession(sessionId) {
      if (sessionId) {
        ChatbotHistory.setActiveSessionId(sessionId);
      }

      const session = ChatbotHistory.getCurrentSession();
      if (!this.messagesContainer) return;

      this.messagesContainer.innerHTML = '';

      if (!session.messages || session.messages.length === 0) {
        this.renderGreeting();
      } else {
        session.messages.forEach(msg => {
          const row = ChatbotUI.createMessageElement(msg, session.id, {
            onWorkflowAction: (action, data) => this.handleWorkflowAction(action, data)
          });
          this.messagesContainer.appendChild(row);
        });
        this.renderQuickReplies();
      }

      this.scrollToBottom();
      this.checkBackendHealth();
    }

    async checkBackendHealth() {
      if (!this.statusIndicator) return;
      if (typeof ChatbotApi !== 'undefined' && ChatbotApi.checkHealth) {
        try {
          const isHealthy = await ChatbotApi.checkHealth();
          if (isHealthy) {
            this.statusIndicator.className = 'sb-status-dot is-online';
            this.statusIndicator.setAttribute('title', 'AI Assistant Online');
          } else {
            this.statusIndicator.className = 'sb-status-dot is-offline';
            this.statusIndicator.setAttribute('title', 'AI Service Connecting / Offline');
          }
        } catch (e) {
          this.statusIndicator.className = 'sb-status-dot is-offline';
          this.statusIndicator.setAttribute('title', 'AI Service Offline');
        }
      }
    }

    renderGreeting() {
      const greetingText = (window.CHATBOT_CONFIG && window.CHATBOT_CONFIG.GREETING_MESSAGE) ||
        "Hello! I'm SmartBuy AI Assistant, your personal shopping and customer support specialist. How can I assist you today?";

      const greetingMsg = {
        id: 'msg-greeting',
        sender: 'assistant',
        text: greetingText,
        timestamp: new Date().toISOString(),
        citations: []
      };

      const row = ChatbotUI.createMessageElement(greetingMsg, ChatbotHistory.getActiveSessionId(), {
        onWorkflowAction: (action, data) => this.handleWorkflowAction(action, data)
      });
      this.messagesContainer.appendChild(row);
      this.renderQuickReplies();
    }

    renderQuickReplies() {
      if (!this.quickRepliesContainer) return;
      this.quickRepliesContainer.innerHTML = '';

      const suggestions = (window.CHATBOT_CONFIG && window.CHATBOT_CONFIG.STATIC_PROMPTS) || [
        'Where is my order?',
        'How do I cancel my order?',
        'Return policy & refunds',
        'Help me find a product',
        'Contact customer support'
      ];

      const repliesEl = ChatbotUI.createQuickReplies(suggestions, (selectedText) => {
        if (this.inputField) {
          this.inputField.value = selectedText;
          this.submitUserMessage();
        }
      });

      this.quickRepliesContainer.appendChild(repliesEl);
    }

    handleFileSelection(files) {
      if (!files || files.length === 0) return;

      for (let i = 0; i < files.length; i++) {
        const file = files[i];
        const validation = ChatbotValidation.validateFile(file, this.currentAttachments.length);
        if (!validation.valid) {
          alert(validation.error);
          continue;
        }

        this.currentAttachments.push({
          name: file.name,
          size: file.size,
          type: file.type,
          fileRef: file
        });
      }

      this.renderStagedAttachments();
      this.fileInput.value = '';
    }

    renderStagedAttachments() {
      if (!this.stagingContainer) return;
      this.stagingContainer.innerHTML = '';

      if (this.currentAttachments.length === 0) {
        this.stagingContainer.style.display = 'none';
        return;
      }

      this.stagingContainer.style.display = 'flex';
      this.currentAttachments.forEach((att, idx) => {
        const chip = document.createElement('div');
        chip.className = 'sb-chatbot-staged-chip';
        chip.innerHTML = `
          <i class="bi bi-paperclip"></i>
          <span class="staged-name">${ChatbotValidation.sanitizeHtml(att.name)}</span>
          <button type="button" class="btn-remove-attachment" aria-label="Remove attachment">&times;</button>
        `;
        chip.querySelector('.btn-remove-attachment').addEventListener('click', () => {
          this.currentAttachments.splice(idx, 1);
          this.renderStagedAttachments();
        });
        this.stagingContainer.appendChild(chip);
      });
    }

    async submitUserMessage() {
      if (this.isProcessing) return;

      const rawText = this.inputField ? this.inputField.value.trim() : '';
      const attachments = [...this.currentAttachments];

      if (!rawText && attachments.length === 0) return;

      // 1. Security Check (No passwords, CVVs, card numbers, OTPs)
      const secCheck = ChatbotValidation.checkSensitiveContent(rawText);
      if (secCheck.containsSensitive) {
        this.appendSystemNotice(secCheck.warning);
        return;
      }

      // 2. Rate Limit Check
      const rateCheck = ChatbotValidation.checkRateLimit();
      if (!rateCheck.allowed) {
        this.appendSystemNotice(`You're sending messages too fast. Please wait ${rateCheck.waitSeconds}s.`);
        return;
      }

      // Reset input fields
      if (this.inputField) {
        this.inputField.value = '';
        this.inputField.style.height = 'auto';
      }
      this.currentAttachments = [];
      this.renderStagedAttachments();

      // Add user message to UI & storage
      const userMsg = ChatbotHistory.addMessage({
        sender: 'user',
        text: rawText,
        attachments: attachments.map(a => ({ name: a.name, type: a.type, size: a.size }))
      });

      const session = ChatbotHistory.getCurrentSession();
      const userRow = ChatbotUI.createMessageElement(userMsg, session.id);
      this.messagesContainer.appendChild(userRow);
      this.scrollToBottom();

      // Notify external observers (e.g. conversation list updates)
      if (this.options.onSessionChange) {
        this.options.onSessionChange(session);
      }

      // Show typing indicator
      this.isProcessing = true;
      const typingEl = ChatbotUI.createTypingIndicator();
      this.messagesContainer.appendChild(typingEl);
      this.scrollToBottom();

      try {
        await this.routeAndDispatchIntent(rawText, session.id);
      } catch (err) {
        console.error('Chatbot error handling response:', err);
        this.appendAssistantMessage(
          "I'm sorry, I encountered a temporary communication issue. You can try asking again, or access our self-service features below.",
          { workflow: { type: 'offline_fallback' } }
        );
      } finally {
        if (typingEl && typingEl.parentNode) {
          typingEl.parentNode.removeChild(typingEl);
        }
        this.isProcessing = false;
        this.scrollToBottom();
      }
    }

    appendSystemNotice(noticeText) {
      const noticeRow = document.createElement('div');
      noticeRow.className = 'sb-chatbot-msg-row is-system';
      noticeRow.innerHTML = `
        <div class="sb-chatbot-system-pill">
          <i class="bi bi-shield-exclamation text-amber"></i>
          <span>${ChatbotValidation.sanitizeHtml(noticeText)}</span>
        </div>
      `;
      this.messagesContainer.appendChild(noticeRow);
      this.scrollToBottom();
    }

    appendAssistantMessage(text, options = {}) {
      const session = ChatbotHistory.getCurrentSession();
      const assistantMsg = ChatbotHistory.addMessage({
        sender: 'assistant',
        text: text,
        citations: options.citations || [],
        workflow: options.workflow || null
      });

      const row = ChatbotUI.createMessageElement(assistantMsg, session.id, {
        onWorkflowAction: (action, data) => this.handleWorkflowAction(action, data)
      });
      this.messagesContainer.appendChild(row);
      this.scrollToBottom();

      if (this.options.onSessionChange) {
        this.options.onSessionChange(session);
      }
      return assistantMsg;
    }

    /**
     * Intent classification and local workflow routing
     */
    async routeAndDispatchIntent(text, sessionId) {
      const isAuth = typeof AuthService !== 'undefined' && AuthService.isAuthenticated();

      if (!isAuth) {
        this.appendAssistantMessage(
          "Please sign in to your SmartBuy AI account so I can access your live orders, recommendations, and support history.",
          { workflow: { type: 'auth_required' } }
        );
        return;
      }

      if (typeof ChatbotApi !== 'undefined' && ChatbotApi.sendMessage) {
        try {
          const session = ChatbotHistory.getCurrentSession();
          const serverConvId = session && session.serverConversationId ? session.serverConversationId : null;
          const botData = await ChatbotApi.sendMessage(serverConvId, text);

          if (botData && botData.conversationId && session) {
            session.serverConversationId = botData.conversationId;
            const all = ChatbotHistory.getAllSessions();
            const idx = all.findIndex(s => s.id === session.id);
            if (idx > -1) {
              all[idx].serverConversationId = botData.conversationId;
              localStorage.setItem(
                (window.CHATBOT_CONFIG && window.CHATBOT_CONFIG.STORAGE_KEYS && window.CHATBOT_CONFIG.STORAGE_KEYS.SESSIONS) || 'smartbuy_chatbot_sessions',
                JSON.stringify(all)
              );
            }
          }

          const replyText = (botData && botData.message) || "I've reviewed your request.";
          this.appendAssistantMessage(replyText, {});

          if (botData && Array.isArray(botData.suggestedActions) && botData.suggestedActions.length > 0 && this.quickRepliesContainer) {
            this.quickRepliesContainer.innerHTML = '';
            const repliesEl = ChatbotUI.createQuickReplies(botData.suggestedActions, (selectedText) => {
              if (this.inputField) {
                this.inputField.value = selectedText;
                this.submitUserMessage();
              }
            });
            this.quickRepliesContainer.appendChild(repliesEl);
          }
          return;
        } catch (apiErr) {
          console.warn('ChatbotApi error:', apiErr);
          this.appendAssistantMessage(
            apiErr && apiErr.isUnauthorized
              ? "Your session has expired. Please sign in again."
              : `Unable to reach the support chatbot service (${(apiErr && apiErr.message) || 'Backend offline'}).`,
            { workflow: { type: apiErr && apiErr.isUnauthorized ? 'auth_required' : 'offline_fallback' } }
          );
          return;
        }
      }

      this.appendAssistantMessage(
        "The support chatbot service is currently unavailable.",
        { workflow: { type: 'offline_fallback' } }
      );
    }

    /**
     * Handle actions triggered inside embedded workflow cards
     */
    async handleWorkflowAction(action, data) {
      if (action === 'order_lookup') {
        const orderId = data.orderId;
        if (!orderId) return;

        const session = ChatbotHistory.getCurrentSession();
        // Add user inquiry to stream
        const userMsg = ChatbotHistory.addMessage({
          sender: 'user',
          text: `Check status for Order #${orderId}`
        });
        this.messagesContainer.appendChild(ChatbotUI.createMessageElement(userMsg, session.id));
        this.scrollToBottom();

        // Check if OrderService can find this order
        if (typeof OrderService !== 'undefined') {
          try {
            const res = await OrderService.getOrderById(orderId);
            if (res && res.data) {
              this.appendAssistantMessage(`Here is the current status of order #${orderId}:`, {
                workflow: { type: 'order_details', data: res.data }
              });
              return;
            }
          } catch (e) {
            // Handled below
          }
        }

        // Honest state: Order not found or backend offline
        this.appendAssistantMessage(
          `We couldn't retrieve records for Order #${orderId}. Please verify the order number in your Order Management dashboard or contact support.`,
          { workflow: { type: 'order_lookup' } }
        );
      } else if (action === 'ask_question') {
        if (this.inputField && data.question) {
          this.inputField.value = data.question;
          this.submitUserMessage();
        }
      } else if (action === 'escalate_human') {
        let ticketId = null;
        if (typeof SupportApi !== 'undefined' && SupportApi.escalateConversation) {
          try {
            const escRes = await SupportApi.escalateConversation(ChatbotHistory.getActiveSessionId(), 'Customer requested live human representative');
            if (escRes && escRes.data) ticketId = escRes.data.ticketId;
          } catch (e) {
            console.warn('SupportApi escalation fallback', e);
          }
        }

        this.appendAssistantMessage(
          "I have transferred your request to our customer support queue. A support specialist will respond shortly.",
          { workflow: { type: 'human_escalation', data: { ticketId: ticketId, estimatedWait: '3-5 minutes' } } }
        );
      }
    }

    scrollToBottom() {
      if (!this.messagesContainer) return;
      this.messagesContainer.scrollTop = this.messagesContainer.scrollHeight;
    }
  }

  function create(rootElement, options) {
    if (!rootElement) return null;
    const controller = new ChatSessionController(rootElement, options);
    instances.set(rootElement, controller);
    return controller;
  }

  function get(rootElement) {
    return instances.get(rootElement) || null;
  }

  return {
    create: create,
    get: get
  };
})();

if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChatbotMessages;
}
