/**
 * SmartBuy AI - Chatbot UI Rendering Module
 * Builds accessible 2D DOM elements for chat bubbles, RAG citations, workflow cards, and indicators.
 */

const ChatbotUI = (function () {
  'use strict';

  const SVG_LOGO_MARK = `
    <svg width="18" height="18" viewBox="0 0 40 40" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
      <rect x="2" y="2" width="36" height="36" rx="9" fill="#2563EB"/>
      <path d="M14 15V13C14 9.68629 16.6863 7 20 7C23.3137 7 26 9.68629 26 13V15" stroke="#FFFFFF" stroke-width="2.5" stroke-linecap="round"/>
      <rect x="10" y="14" width="20" height="19" rx="4" fill="#FFFFFF"/>
      <path d="M20 18L21.1 21.4H24.7L21.8 23.5L22.9 26.9L20 24.8L17.1 26.9L18.2 23.5L15.3 21.4H18.9L20 18Z" fill="#2563EB"/>
    </svg>
  `;

  /**
   * Simple markdown-to-HTML parser (escapes HTML first, supports bold, italic, code, lists, linebreaks)
   * @param {string} text
   * @returns {string}
   */
  function formatMessageText(text) {
    if (!text) return '';
    // First escape HTML entities
    let safe = ChatbotValidation.sanitizeHtml(text);

    // Code blocks ```code```
    safe = safe.replace(/```([\s\S]*?)```/g, '<pre class="sb-code-block"><code>$1</code></pre>');

    // Inline code `code`
    safe = safe.replace(/`([^`]+)`/g, '<code class="sb-inline-code">$1</code>');

    // Bold **text** or __text__
    safe = safe.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
    safe = safe.replace(/__([^_]+)__/g, '<strong>$1</strong>');

    // Italic *text* or _text_
    safe = safe.replace(/\*([^*]+)\*/g, '<em>$1</em>');
    safe = safe.replace(/_([^_]+)_/g, '<em>$1</em>');

    // Unordered lists (- item or * item)
    safe = safe.replace(/(?:^|\n)[-*]\s+(.+)/g, '<li class="sb-list-item">$1</li>');
    safe = safe.replace(/(<li class="sb-list-item">.*<\/li>)/s, '<ul class="sb-msg-list">$1</ul>');

    // Line breaks to <br> (except inside pre/ul)
    safe = safe.replace(/\n\n+/g, '</p><p>').replace(/\n/g, '<br>');
    return `<p>${safe}</p>`;
  }

  /**
   * Format ISO timestamp to readable time (e.g. "10:45 AM")
   * @param {string|Date} timestamp
   * @returns {string}
   */
  function formatTime(timestamp) {
    if (!timestamp) return '';
    try {
      const date = new Date(timestamp);
      return date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    } catch (e) {
      return '';
    }
  }

  /**
   * Create message DOM row
   * @param {Object} msg
   * @param {string} convId
   * @param {Object} callbacks - { onRetry, onRegenerate, onWorkflowAction }
   * @returns {HTMLElement}
   */
  function createMessageElement(msg, convId, callbacks = {}) {
    const row = document.createElement('div');
    row.className = `sb-chatbot-msg-row ${msg.sender === 'user' ? 'is-user' : msg.sender === 'assistant' ? 'is-assistant' : 'is-system'}`;
    row.dataset.msgId = msg.id;

    if (msg.sender === 'system') {
      row.innerHTML = `
        <div class="sb-chatbot-system-pill">
          <i class="bi bi-info-circle"></i>
          <span>${ChatbotValidation.sanitizeHtml(msg.text)}</span>
        </div>
      `;
      return row;
    }

    if (msg.sender === 'user') {
      let attachmentsHtml = '';
      if (msg.attachments && msg.attachments.length > 0) {
        attachmentsHtml = `
          <div class="sb-chatbot-msg-attachments">
            ${msg.attachments.map(att => `
              <div class="sb-chatbot-attachment-item">
                <i class="bi ${att.type && att.type.startsWith('image/') ? 'bi-file-earmark-image' : 'bi-file-earmark-text'}"></i>
                <span class="sb-attachment-name" title="${ChatbotValidation.sanitizeHtml(att.name)}">${ChatbotValidation.sanitizeHtml(att.name)}</span>
              </div>
            `).join('')}
          </div>
        `;
      }

      row.innerHTML = `
        <div class="sb-chatbot-bubble sb-chatbot-bubble-user">
          <div class="sb-chatbot-msg-text">${formatMessageText(msg.text)}</div>
          ${attachmentsHtml}
          <div class="sb-chatbot-msg-meta">
            <span class="sb-chatbot-msg-time">${formatTime(msg.timestamp)}</span>
            <span class="sb-chatbot-msg-status"><i class="bi ${msg.status === 'error' ? 'bi-exclamation-circle text-danger' : 'bi-check2'}"></i></span>
          </div>
        </div>
      `;
      return row;
    }

    // Assistant Message
    const avatarBox = document.createElement('div');
    avatarBox.className = 'sb-chatbot-avatar';
    avatarBox.setAttribute('title', 'SmartBuy AI Assistant');
    avatarBox.innerHTML = SVG_LOGO_MARK;

    const bubbleBox = document.createElement('div');
    bubbleBox.className = 'sb-chatbot-bubble sb-chatbot-bubble-assistant';

    // Formatted text
    const textDiv = document.createElement('div');
    textDiv.className = 'sb-chatbot-msg-text';
    textDiv.innerHTML = formatMessageText(msg.text);
    bubbleBox.appendChild(textDiv);

    // RAG Source Citations
    if (msg.citations && msg.citations.length > 0) {
      const citationsContainer = createCitationsElement(msg.citations);
      bubbleBox.appendChild(citationsContainer);
    }

    // Embedded Workflow Card
    if (msg.workflow) {
      const workflowCard = createWorkflowCard(msg.workflow, callbacks.onWorkflowAction);
      if (workflowCard) {
        bubbleBox.appendChild(workflowCard);
      }
    }

    // Message Actions Toolbar
    const actionsToolbar = document.createElement('div');
    actionsToolbar.className = 'sb-chatbot-msg-actions';

    // Timestamp
    const timeSpan = document.createElement('span');
    timeSpan.className = 'sb-chatbot-msg-time';
    timeSpan.textContent = formatTime(msg.timestamp);
    actionsToolbar.appendChild(timeSpan);

    // Copy Button
    const copyBtn = document.createElement('button');
    copyBtn.type = 'button';
    copyBtn.className = 'sb-chatbot-msg-btn';
    copyBtn.setAttribute('title', 'Copy response');
    copyBtn.setAttribute('aria-label', 'Copy response to clipboard');
    copyBtn.innerHTML = '<i class="bi bi-copy"></i>';
    copyBtn.addEventListener('click', () => {
      ChatbotFeedback.copyMessageText(msg.text, copyBtn);
    });
    actionsToolbar.appendChild(copyBtn);

    // Helpful (Thumb Up)
    const helpfulBtn = document.createElement('button');
    helpfulBtn.type = 'button';
    helpfulBtn.className = `sb-chatbot-msg-btn ${msg.feedback === 'helpful' ? 'active' : ''}`;
    helpfulBtn.dataset.feedbackVote = 'helpful';
    helpfulBtn.setAttribute('title', 'Helpful');
    helpfulBtn.setAttribute('aria-label', 'Mark response as helpful');
    helpfulBtn.innerHTML = '<i class="bi bi-hand-thumbs-up"></i>';
    helpfulBtn.addEventListener('click', () => {
      ChatbotFeedback.voteMessage(convId, msg.id, 'helpful', helpfulBtn);
    });
    actionsToolbar.appendChild(helpfulBtn);

    // Unhelpful (Thumb Down)
    const unhelpfulBtn = document.createElement('button');
    unhelpfulBtn.type = 'button';
    unhelpfulBtn.className = `sb-chatbot-msg-btn ${msg.feedback === 'unhelpful' ? 'active' : ''}`;
    unhelpfulBtn.dataset.feedbackVote = 'unhelpful';
    unhelpfulBtn.setAttribute('title', 'Not helpful');
    unhelpfulBtn.setAttribute('aria-label', 'Mark response as not helpful');
    unhelpfulBtn.innerHTML = '<i class="bi bi-hand-thumbs-down"></i>';
    unhelpfulBtn.addEventListener('click', () => {
      ChatbotFeedback.voteMessage(convId, msg.id, 'unhelpful', unhelpfulBtn);
    });
    actionsToolbar.appendChild(unhelpfulBtn);

    bubbleBox.appendChild(actionsToolbar);

    row.appendChild(avatarBox);
    row.appendChild(bubbleBox);
    return row;
  }

  /**
   * Render RAG source citation container
   * @param {Array<Object>} citations
   * @returns {HTMLElement}
   */
  function createCitationsElement(citations) {
    const wrap = document.createElement('div');
    wrap.className = 'sb-chatbot-citations';

    const header = document.createElement('div');
    header.className = 'sb-chatbot-citations-header';
    header.innerHTML = `
      <i class="bi bi-journal-check"></i>
      <span>Verified Knowledge Sources (${citations.length})</span>
      <i class="bi bi-chevron-down ms-auto sb-chevron-icon"></i>
    `;

    const list = document.createElement('div');
    list.className = 'sb-chatbot-citations-list';
    list.style.display = 'none';

    citations.forEach((cit, index) => {
      const item = document.createElement('div');
      item.className = 'sb-chatbot-citation-item';
      item.innerHTML = `
        <div class="sb-citation-badge">[${index + 1}]</div>
        <div class="sb-citation-body">
          <div class="sb-citation-title">${ChatbotValidation.sanitizeHtml(cit.title || 'Knowledge Base Document')}</div>
          ${cit.snippet ? `<div class="sb-citation-snippet">"${ChatbotValidation.sanitizeHtml(cit.snippet)}"</div>` : ''}
          ${cit.source ? `<div class="sb-citation-source"><i class="bi bi-link-45deg"></i> ${ChatbotValidation.sanitizeHtml(cit.source)}</div>` : ''}
        </div>
      `;
      list.appendChild(item);
    });

    header.addEventListener('click', () => {
      const isVisible = list.style.display === 'block';
      list.style.display = isVisible ? 'none' : 'block';
      header.classList.toggle('is-expanded', !isVisible);
    });

    wrap.appendChild(header);
    wrap.appendChild(list);
    return wrap;
  }

  /**
   * Render interactive workflow card
   * @param {Object} workflow - { type, data }
   * @param {Function} onAction
   * @returns {HTMLElement|null}
   */
  function createWorkflowCard(workflow, onAction) {
    if (!workflow || !workflow.type) return null;

    const card = document.createElement('div');
    card.className = `sb-chatbot-workflow-card workflow-${workflow.type}`;

    switch (workflow.type) {
      case 'auth_required':
        card.innerHTML = `
          <div class="sb-wf-header">
            <i class="bi bi-shield-lock text-royal-blue"></i>
            <strong>Authentication Required</strong>
          </div>
          <p class="sb-wf-desc">Please sign in to your SmartBuy AI customer account to access your private orders, deliveries, and returns.</p>
          <div class="sb-wf-actions">
            <a href="login.html" class="btn btn-primary btn-sm"><i class="bi bi-box-arrow-in-right"></i> Sign In</a>
            <a href="register.html" class="btn btn-outline-secondary btn-sm">Create Account</a>
          </div>
        `;
        break;

      case 'order_lookup':
        card.innerHTML = `
          <div class="sb-wf-header">
            <i class="bi bi-receipt text-royal-blue"></i>
            <strong>Track Your Order</strong>
          </div>
          <p class="sb-wf-desc">Enter your Order ID or tracking reference below:</p>
          <form class="sb-wf-form" data-workflow-action="order_lookup">
            <div class="input-group">
              <input type="text" class="form-control form-control-sm" name="orderId" placeholder="e.g. SB-10492" required>
              <button class="btn btn-primary btn-sm" type="submit"><i class="bi bi-search"></i> Track</button>
            </div>
          </form>
        `;
        const form = card.querySelector('form');
        form.addEventListener('submit', (e) => {
          e.preventDefault();
          const orderId = form.elements['orderId'].value.trim();
          if (onAction) onAction('order_lookup', { orderId });
        });
        break;

      case 'order_details':
        const order = workflow.data;
        if (!order) {
          card.innerHTML = `
            <div class="sb-wf-header">
              <i class="bi bi-receipt text-muted"></i>
              <strong>Order Information</strong>
            </div>
            <p class="sb-wf-desc text-muted">No order details could be retrieved at this moment.</p>
          `;
          break;
        }

        card.innerHTML = `
          <div class="sb-wf-header">
            <i class="bi bi-receipt text-royal-blue"></i>
            <strong>Order #${ChatbotValidation.sanitizeHtml(order.id || order.orderId || '')}</strong>
            <span class="badge bg-primary ms-auto">${ChatbotValidation.sanitizeHtml(order.status || 'Pending')}</span>
          </div>
          <div class="sb-wf-meta-grid">
            <div class="sb-meta-item"><span>Date:</span> <strong>${order.createdAt ? new Date(order.createdAt).toLocaleDateString() : 'Recent'}</strong></div>
            <div class="sb-meta-item"><span>Total:</span> <strong>$${order.totalAmount || order.total || '0.00'}</strong></div>
            <div class="sb-meta-item"><span>Items:</span> <strong>${order.items ? order.items.length : 1}</strong></div>
            <div class="sb-meta-item"><span>Payment:</span> <strong>${order.paymentStatus || 'Verified'}</strong></div>
          </div>
          <div class="sb-wf-actions mt-2">
            <a href="delivery-tracking.html?orderId=${encodeURIComponent(order.id || '')}" class="btn btn-primary btn-sm"><i class="bi bi-truck"></i> Live Tracking</a>
            <a href="order-management.html" class="btn btn-outline-secondary btn-sm">All Orders</a>
          </div>
        `;
        break;

      case 'delivery_tracking':
        const trackData = workflow.data || {};
        card.innerHTML = `
          <div class="sb-wf-header">
            <i class="bi bi-truck text-royal-blue"></i>
            <strong>Delivery Status</strong>
            <span class="badge bg-success ms-auto">${ChatbotValidation.sanitizeHtml(trackData.status || 'In Transit')}</span>
          </div>
          <div class="sb-tracking-timeline">
            <div class="sb-timeline-step is-complete">
              <div class="step-dot"><i class="bi bi-check"></i></div>
              <div class="step-info"><span class="step-title">Order Placed</span></div>
            </div>
            <div class="sb-timeline-step is-complete">
              <div class="step-dot"><i class="bi bi-check"></i></div>
              <div class="step-info"><span class="step-title">Dispatched</span></div>
            </div>
            <div class="sb-timeline-step is-active">
              <div class="step-dot"><i class="bi bi-arrow-repeat"></i></div>
              <div class="step-info"><span class="step-title">In Transit</span></div>
            </div>
            <div class="sb-timeline-step">
              <div class="step-dot"></div>
              <div class="step-info"><span class="step-title">Delivered</span></div>
            </div>
          </div>
          <div class="sb-wf-actions mt-3">
            <a href="delivery-tracking.html" class="btn btn-outline-primary btn-sm"><i class="bi bi-geo-alt"></i> Detailed Tracking Page</a>
          </div>
        `;
        break;

      case 'return_request':
        card.innerHTML = `
          <div class="sb-wf-header">
            <i class="bi bi-arrow-return-left text-royal-blue"></i>
            <strong>Returns & Refunds Assistant</strong>
          </div>
          <p class="sb-wf-desc">You can initiate a return within 30 days of receiving your order.</p>
          <div class="sb-wf-actions">
            <a href="returns-cancellation.html" class="btn btn-primary btn-sm"><i class="bi bi-box-arrow-up-right"></i> Open Return Request</a>
            <button type="button" class="btn btn-outline-secondary btn-sm" data-action="explain_policy">Return Policy</button>
          </div>
        `;
        const policyBtn = card.querySelector('[data-action="explain_policy"]');
        if (policyBtn) {
          policyBtn.addEventListener('click', () => {
            if (onAction) onAction('ask_question', { question: 'What is the return and refund policy?' });
          });
        }
        break;

      case 'complaint_request':
        card.innerHTML = `
          <div class="sb-wf-header">
            <i class="bi bi-headset text-royal-blue"></i>
            <strong>Customer Complaint Service</strong>
          </div>
          <p class="sb-wf-desc">We take customer satisfaction seriously. Lodge an official complaint for expedited supervisor review.</p>
          <div class="sb-wf-actions">
            <a href="help-support.html#complaint" class="btn btn-primary btn-sm"><i class="bi bi-pencil-square"></i> File Official Complaint</a>
            <button type="button" class="btn btn-outline-primary btn-sm" data-action="escalate_human"><i class="bi bi-person-headset"></i> Talk to Agent</button>
          </div>
        `;
        const escBtn = card.querySelector('[data-action="escalate_human"]');
        if (escBtn) {
          escBtn.addEventListener('click', () => {
            if (onAction) onAction('escalate_human', {});
          });
        }
        break;

      case 'human_escalation':
        const escData = workflow.data || {};
        card.innerHTML = `
          <div class="sb-wf-header text-royal-blue">
            <i class="bi bi-person-headset"></i>
            <strong>Human Support Escalation</strong>
          </div>
          <div class="sb-escalation-banner">
            <div class="d-flex align-items-center gap-2 mb-2">
              <span class="sb-status-indicator ${escData.ticketId ? 'online' : 'syncing'}"></span>
              <strong>${escData.ticketId ? `Ticket #${ChatbotValidation.sanitizeHtml(escData.ticketId)} Created` : 'Connecting to Support Queue...'}</strong>
            </div>
            <p class="small text-muted mb-2">A support specialist has been notified with your conversation context.</p>
            <div class="small">Estimated response time: <strong>${escData.estimatedWait || '2-5 minutes'}</strong></div>
          </div>
          <div class="sb-wf-actions mt-3">
            <a href="help-support.html" class="btn btn-outline-secondary btn-sm"><i class="bi bi-telephone"></i> Call Support</a>
          </div>
        `;
        break;

      case 'offline_fallback':
        card.innerHTML = `
          <div class="sb-wf-header text-amber">
            <i class="bi bi-cloud-slash"></i>
            <strong>AI Services Offline</strong>
          </div>
          <p class="sb-wf-desc">The AI inference backend is currently not connected. You can still navigate our self-service tools:</p>
          <div class="sb-wf-actions">
            <a href="order-management.html" class="btn btn-outline-primary btn-sm"><i class="bi bi-receipt"></i> Orders</a>
            <a href="products.html" class="btn btn-outline-primary btn-sm"><i class="bi bi-grid"></i> Products</a>
            <a href="help-support.html" class="btn btn-outline-secondary btn-sm"><i class="bi bi-life-preserver"></i> Help Center</a>
          </div>
        `;
        break;

      default:
        return null;
    }

    return card;
  }

  /**
   * Render Typing Indicator
   * @returns {HTMLElement}
   */
  function createTypingIndicator() {
    const row = document.createElement('div');
    row.className = 'sb-chatbot-msg-row is-assistant sb-typing-row';
    row.id = 'sb-chatbot-typing-indicator';

    row.innerHTML = `
      <div class="sb-chatbot-avatar" aria-hidden="true">${SVG_LOGO_MARK}</div>
      <div class="sb-chatbot-bubble sb-chatbot-bubble-assistant">
        <div class="sb-typing-indicator" aria-label="SmartBuy AI Assistant is thinking">
          <span class="sb-typing-dot"></span>
          <span class="sb-typing-dot"></span>
          <span class="sb-typing-dot"></span>
        </div>
      </div>
    `;
    return row;
  }

  /**
   * Render Date Divider
   * @param {string} dateText
   * @returns {HTMLElement}
   */
  function createDateDivider(dateText) {
    const divider = document.createElement('div');
    divider.className = 'sb-chatbot-date-divider';
    divider.innerHTML = `<span>${ChatbotValidation.sanitizeHtml(dateText)}</span>`;
    return divider;
  }

  /**
   * Render Quick Reply Suggestions
   * @param {Array<string>} suggestions
   * @param {Function} onClick
   * @returns {HTMLElement}
   */
  function createQuickReplies(suggestions, onClick) {
    const container = document.createElement('div');
    container.className = 'sb-chatbot-quick-replies';

    if (!suggestions || suggestions.length === 0) return container;

    suggestions.forEach(text => {
      const chip = document.createElement('button');
      chip.type = 'button';
      chip.className = 'sb-chatbot-chip';
      chip.textContent = text;
      chip.addEventListener('click', () => {
        if (onClick) onClick(text);
      });
      container.appendChild(chip);
    });

    return container;
  }

  return {
    formatMessageText: formatMessageText,
    formatTime: formatTime,
    createMessageElement: createMessageElement,
    createCitationsElement: createCitationsElement,
    createWorkflowCard: createWorkflowCard,
    createTypingIndicator: createTypingIndicator,
    createDateDivider: createDateDivider,
    createQuickReplies: createQuickReplies
  };
})();

if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChatbotUI;
}
