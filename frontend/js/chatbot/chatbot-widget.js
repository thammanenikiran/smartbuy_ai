/**
 * SmartBuy AI - Floating Customer Support Chatbot Widget Controller
 * Injects and manages the floating trigger button, modal window, history drawer, and dock bar.
 */

const ChatbotWidget = (function () {
  'use strict';

  let widgetContainer = null;
  let chatWindow = null;
  let minimizedBar = null;
  let launcherBtn = null;
  let historyDrawer = null;
  let sessionController = null;

  const SVG_LOGO = `
    <svg width="24" height="24" viewBox="0 0 40 40" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
      <rect x="2" y="2" width="36" height="36" rx="9" fill="#2563EB"/>
      <path d="M14 15V13C14 9.68629 16.6863 7 20 7C23.3137 7 26 9.68629 26 13V15" stroke="#FFFFFF" stroke-width="2.5" stroke-linecap="round"/>
      <rect x="10" y="14" width="20" height="19" rx="4" fill="#FFFFFF"/>
      <path d="M20 18L21.1 21.4H24.7L21.8 23.5L22.9 26.9L20 24.8L17.1 26.9L18.2 23.5L15.3 21.4H18.9L20 18Z" fill="#2563EB"/>
    </svg>
  `;

  /**
   * Inject widget HTML skeleton if not already present in the DOM
   */
  function ensureWidgetDom() {
    if (document.getElementById('smartbuy-chatbot-root')) return;

    const wrapper = document.createElement('div');
    wrapper.id = 'smartbuy-chatbot-root';
    wrapper.className = 'sb-chatbot-root-container';

    wrapper.innerHTML = `
      <!-- Floating Trigger Button -->
      <aside class="sb-chatbot-widget" id="sb-chatbot-widget" aria-label="Customer Support Assistant">
        <div class="sb-chatbot-attention-pill" id="sb-chatbot-attention-pill">
          <span>Need help? Ask SmartBuy AI</span>
          <button type="button" class="btn-close-pill" aria-label="Dismiss">&times;</button>
        </div>
        <button type="button" class="sb-chatbot-launcher-btn" id="sb-chatbot-launcher" aria-label="Open SmartBuy AI Customer Support" title="Chat with SmartBuy AI Assistant">
          <span class="launcher-icon">${SVG_LOGO}</span>
          <span class="sb-chatbot-badge" id="sb-chatbot-unread-badge" style="display: none;">1</span>
        </button>
      </aside>

      <!-- Minimized Dock Bar -->
      <div class="sb-chatbot-minimized-bar" id="sb-chatbot-minimized-bar" style="display: none;">
        <div class="sb-min-info">
          <span class="sb-status-dot is-online" data-chatbot-status></span>
          <strong>SmartBuy AI Assistant</strong>
        </div>
        <div class="sb-min-controls">
          <button type="button" class="btn-min-action" id="sb-min-expand" title="Restore Chat" aria-label="Restore Chat">
            <i class="bi bi-chevron-up"></i>
          </button>
          <button type="button" class="btn-min-action" id="sb-min-close" title="Close Chat" aria-label="Close Chat">
            <i class="bi bi-x-lg"></i>
          </button>
        </div>
      </div>

      <!-- Floating Chat Window -->
      <section class="sb-chatbot-window" id="sb-chatbot-window" role="dialog" aria-modal="true" aria-labelledby="sb-chatbot-title" style="display: none;">
        <!-- Header -->
        <header class="sb-chatbot-window-header">
          <div class="sb-chatbot-header-brand">
            <div class="sb-header-logo-box">${SVG_LOGO}</div>
            <div class="sb-header-text">
              <h2 class="sb-chatbot-title" id="sb-chatbot-title">SmartBuy AI Assistant</h2>
              <div class="sb-chatbot-status-row">
                <span class="sb-status-dot is-online" data-chatbot-status></span>
                <span class="sb-status-text">Your personal shopping and support assistant</span>
              </div>
            </div>
          </div>
          <div class="sb-chatbot-header-actions">
            <button type="button" class="btn-icon-chatbot" id="sb-btn-new-chat" title="New Conversation" aria-label="New Conversation">
              <i class="bi bi-plus-lg"></i>
            </button>
            <button type="button" class="btn-icon-chatbot" id="sb-btn-history" title="Conversation History" aria-label="Conversation History">
              <i class="bi bi-clock-history"></i>
            </button>
            <a href="chat.html" class="btn-icon-chatbot" title="Open Full Screen Chat" aria-label="Open Full Screen Support Chat">
              <i class="bi bi-arrows-angle-expand"></i>
            </a>
            <button type="button" class="btn-icon-chatbot" id="sb-btn-minimize" title="Minimize" aria-label="Minimize Chat Window" data-action="minimize">
              <i class="bi bi-dash-lg"></i>
            </button>
            <button type="button" class="btn-icon-chatbot" id="sb-btn-close" title="Close" aria-label="Close Chat Window">
              <i class="bi bi-x-lg"></i>
            </button>
          </div>
        </header>

        <!-- History Drawer -->
        <div class="sb-chatbot-history-drawer" id="sb-chatbot-history-drawer" style="display: none;">
          <div class="sb-history-header">
            <h3>Conversation History</h3>
            <button type="button" class="btn-icon-chatbot" id="sb-btn-close-history" aria-label="Close History">
              <i class="bi bi-x-lg"></i>
            </button>
          </div>
          <div class="sb-history-search">
            <input type="text" id="sb-history-search-input" placeholder="Search conversations..." aria-label="Search conversations">
          </div>
          <div class="sb-history-list" id="sb-history-list"></div>
          <div class="sb-history-footer">
            <button type="button" class="btn btn-outline-primary btn-sm w-100" id="sb-history-btn-new">
              <i class="bi bi-plus-circle"></i> Start New Conversation
            </button>
          </div>
        </div>

        <!-- Messages Area -->
        <main class="sb-chatbot-messages" data-chatbot-messages aria-live="polite" tabindex="0"></main>

        <!-- Staged Attachments Container -->
        <div class="sb-chatbot-staging-container" data-chatbot-staging style="display: none;"></div>

        <!-- Quick Reply Chips -->
        <nav class="sb-chatbot-quick-replies-wrap" data-chatbot-quick-replies aria-label="Suggested Questions"></nav>

        <!-- Input Console -->
        <footer class="sb-chatbot-input-console">
          <input type="file" data-chatbot-file-input multiple accept="image/*,.pdf,.txt" style="display: none;">
          <button type="button" class="btn-chatbot-action" data-chatbot-attach title="Attach image or document (Max 5MB)" aria-label="Attach file">
            <i class="bi bi-paperclip"></i>
          </button>
          <div class="sb-input-field-wrap">
            <textarea class="sb-chatbot-input-textarea" data-chatbot-input placeholder="Ask about orders, returns, products..." rows="1" aria-label="Type your message"></textarea>
          </div>
          <button type="button" class="btn-chatbot-send" data-chatbot-send title="Send message" aria-label="Send message">
            <i class="bi bi-send-fill"></i>
          </button>
        </footer>
        <div class="sb-chatbot-disclaimer">SmartBuy AI Assistant &bull; Always verify critical banking details</div>
      </section>
    `;

    document.body.appendChild(wrapper);
  }

  /**
   * Bind event listeners for widget controls
   */
  function initWidget() {
    ensureWidgetDom();

    widgetContainer = document.getElementById('sb-chatbot-widget');
    chatWindow = document.getElementById('sb-chatbot-window');
    minimizedBar = document.getElementById('sb-chatbot-minimized-bar');
    launcherBtn = document.getElementById('sb-chatbot-launcher');
    historyDrawer = document.getElementById('sb-chatbot-history-drawer');

    const attentionPill = document.getElementById('sb-chatbot-attention-pill');
    const closePillBtn = attentionPill ? attentionPill.querySelector('.btn-close-pill') : null;

    if (closePillBtn) {
      closePillBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        attentionPill.style.display = 'none';
      });
    }

    // Toggle window on launcher click
    if (launcherBtn) {
      launcherBtn.addEventListener('click', () => {
        if (attentionPill) attentionPill.style.display = 'none';
        openWindow();
      });
    }

    // Window header buttons
    const closeBtn = document.getElementById('sb-btn-close');
    if (closeBtn) {
      closeBtn.addEventListener('click', () => closeWindow());
    }

    const minBtn = document.getElementById('sb-btn-minimize');
    if (minBtn) {
      minBtn.addEventListener('click', () => minimizeWindow());
    }

    const newChatBtn = document.getElementById('sb-btn-new-chat');
    if (newChatBtn) {
      newChatBtn.addEventListener('click', () => {
        ChatbotHistory.createNewSession('New Conversation');
        if (sessionController) sessionController.loadSession();
        closeHistory();
      });
    }

    const historyBtn = document.getElementById('sb-btn-history');
    if (historyBtn) {
      historyBtn.addEventListener('click', () => toggleHistory());
    }

    const closeHistoryBtn = document.getElementById('sb-btn-close-history');
    if (closeHistoryBtn) {
      closeHistoryBtn.addEventListener('click', () => closeHistory());
    }

    const historyNewBtn = document.getElementById('sb-history-btn-new');
    if (historyNewBtn) {
      historyNewBtn.addEventListener('click', () => {
        ChatbotHistory.createNewSession('New Conversation');
        if (sessionController) sessionController.loadSession();
        closeHistory();
      });
    }

    const historySearchInput = document.getElementById('sb-history-search-input');
    if (historySearchInput) {
      historySearchInput.addEventListener('input', (e) => {
        renderHistoryList(e.target.value);
      });
    }

    // Minimized bar controls
    const minExpandBtn = document.getElementById('sb-min-expand');
    if (minExpandBtn) {
      minExpandBtn.addEventListener('click', () => restoreFromMinimize());
    }

    const minCloseBtn = document.getElementById('sb-min-close');
    if (minCloseBtn) {
      minCloseBtn.addEventListener('click', () => {
        minimizedBar.style.display = 'none';
        widgetContainer.style.display = 'flex';
      });
    }

    // Keyboard ESC to close or minimize
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && chatWindow && chatWindow.style.display === 'flex') {
        minimizeWindow();
      }
    });

    // Initialize session controller on chat window
    sessionController = ChatbotMessages.create(chatWindow, {
      isFullPage: false,
      onSessionChange: () => {
        if (historyDrawer && historyDrawer.style.display === 'flex') {
          renderHistoryList();
        }
      }
    });
  }

  function openWindow() {
    if (!chatWindow) return;
    chatWindow.style.display = 'flex';
    minimizedBar.style.display = 'none';
    widgetContainer.style.display = 'none';

    // Focus input
    const input = chatWindow.querySelector('[data-chatbot-input]');
    if (input) input.focus();

    if (sessionController) {
      sessionController.scrollToBottom();
    }
  }

  function closeWindow() {
    if (!chatWindow) return;
    chatWindow.style.display = 'none';
    minimizedBar.style.display = 'none';
    widgetContainer.style.display = 'flex';
    closeHistory();
  }

  function minimizeWindow() {
    if (!chatWindow) return;
    chatWindow.style.display = 'none';
    minimizedBar.style.display = 'flex';
    widgetContainer.style.display = 'none';
    closeHistory();
  }

  function restoreFromMinimize() {
    minimizedBar.style.display = 'none';
    openWindow();
  }

  function toggleHistory() {
    if (!historyDrawer) return;
    const isVisible = historyDrawer.style.display === 'flex';
    if (isVisible) {
      closeHistory();
    } else {
      openHistory();
    }
  }

  function openHistory() {
    if (!historyDrawer) return;
    historyDrawer.style.display = 'flex';
    renderHistoryList();
  }

  function closeHistory() {
    if (!historyDrawer) return;
    historyDrawer.style.display = 'none';
  }

  function renderHistoryList(filterQuery = '') {
    const listEl = document.getElementById('sb-history-list');
    if (!listEl) return;

    listEl.innerHTML = '';
    const sessions = filterQuery ? ChatbotHistory.searchSessions(filterQuery) : ChatbotHistory.getAllSessions();
    const activeId = ChatbotHistory.getActiveSessionId();

    if (sessions.length === 0) {
      listEl.innerHTML = `
        <div class="sb-history-empty">
          <i class="bi bi-chat-left-dots"></i>
          <p>${filterQuery ? 'No matching conversations' : 'No previous conversations'}</p>
        </div>
      `;
      return;
    }

    sessions.forEach(sess => {
      const item = document.createElement('div');
      item.className = `sb-history-item ${sess.id === activeId ? 'is-active' : ''}`;
      item.innerHTML = `
        <div class="sb-history-item-body">
          <div class="sb-history-item-title" title="${ChatbotValidation.sanitizeHtml(sess.title)}">${ChatbotValidation.sanitizeHtml(sess.title)}</div>
          <div class="sb-history-item-date">${new Date(sess.updatedAt).toLocaleDateString()} &bull; ${sess.messages ? sess.messages.length : 0} msgs</div>
        </div>
        <div class="sb-history-item-actions">
          <button type="button" class="btn-action-history" data-action="rename" title="Rename" aria-label="Rename conversation"><i class="bi bi-pencil"></i></button>
          <button type="button" class="btn-action-history" data-action="delete" title="Delete" aria-label="Delete conversation"><i class="bi bi-trash"></i></button>
        </div>
      `;

      item.querySelector('.sb-history-item-body').addEventListener('click', () => {
        sessionController.loadSession(sess.id);
        closeHistory();
      });

      item.querySelector('[data-action="rename"]').addEventListener('click', (e) => {
        e.stopPropagation();
        const newTitle = prompt('Enter new conversation title:', sess.title);
        if (newTitle && newTitle.trim()) {
          ChatbotHistory.renameSession(sess.id, newTitle.trim());
          renderHistoryList(filterQuery);
        }
      });

      item.querySelector('[data-action="delete"]').addEventListener('click', (e) => {
        e.stopPropagation();
        if (confirm('Are you sure you want to delete this conversation?')) {
          ChatbotHistory.deleteSession(sess.id);
          sessionController.loadSession();
          renderHistoryList(filterQuery);
        }
      });

      listEl.appendChild(item);
    });
  }

  // Auto-initialize when DOM is ready
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initWidget);
  } else {
    initWidget();
  }

  return {
    init: initWidget,
    open: openWindow,
    close: closeWindow,
    minimize: minimizeWindow
  };
})();

if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChatbotWidget;
}
