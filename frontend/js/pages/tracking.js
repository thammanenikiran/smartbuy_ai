/**
 * SMARTBUY AI - Order & Delivery Tracking Controller
 * Queries GET /api/orders/{id} and GET /api/orders/{id}/tracking.
 * Displays real backend ShipmentResponse events with zero fabricated timestamps.
 */

const TrackingPage = {
  async init() {
    this.initSearchForm();

    if (!window.AuthService || !AuthService.isAuthenticated()) {
      const container = document.getElementById("tracking-result-container");
      if (container) {
        UIState.renderUnauthorized(container, {
          title: "Sign In Required for Order Tracking",
          message: "Order and delivery tracking is protected. Please sign in to inspect your shipments.",
          loginUrl: `login.html?redirect=${encodeURIComponent(`tracking.html${window.location.search}`)}`
        });
      }
      return;
    }

    const params = new URLSearchParams(window.location.search);
    const orderId = params.get("orderId");
    if (orderId) {
      const searchInput = document.getElementById("tracking-order-input");
      if (searchInput) searchInput.value = orderId;
      await this.trackOrder(orderId);
    }
  },

  initSearchForm() {
    const form = document.getElementById("tracking-search-form");
    if (!form) return;

    form.addEventListener("submit", (e) => {
      e.preventDefault();
      const input = document.getElementById("tracking-order-input");
      const orderId = input ? input.value.trim() : "";
      if (!orderId) {
        UIState.showToast("Please enter a valid numeric Order ID.", "warning");
        return;
      }
      this.trackOrder(orderId);
    });
  },

  async trackOrder(orderId) {
    const container = document.getElementById("tracking-result-container");
    if (!container) return;

    if (!window.AuthService || !AuthService.isAuthenticated()) {
      UIState.renderUnauthorized(container, {
        title: "Sign In Required",
        message: "Please sign in to track your order.",
        loginUrl: "login.html?redirect=tracking.html"
      });
      return;
    }

    container.innerHTML = `
      <div style="padding: 5rem 0; text-align: center;">
        <i class="bi bi-arrow-clockwise spin-icon" style="font-size: 2.5rem; color: #4569E8;"></i>
        <p style="margin-top: 1rem; color: #64748B;">Querying delivery telemetry for Order #${UIState.escapeHTML(orderId)}...</p>
      </div>
    `;

    try {
      const order = await OrderService.getOrderById(orderId);
      let shipment = null;
      const canHaveShipment = order && !["PENDING_PAYMENT", "CONFIRMED", "CANCELLED"].includes(order.status);
      if (canHaveShipment) {
        shipment = await OrderService.getDeliveryTracking(orderId).catch(() => null);
      }

      if (!order && !shipment) {
        throw new Error(`Order #${orderId} was not found.`);
      }

      this.renderTrackingDetails(container, orderId, order, shipment);
    } catch (err) {
      UIState.renderError(container, {
        title: "Order Tracking Unavailable",
        message: err.message,
        error: err,
        retryCallback: () => this.trackOrder(orderId)
      });
    }
  },

  renderTrackingDetails(container, orderId, order, shipment) {
    const shipmentStatus = shipment ? shipment.status : null;
    const orderStatus = order ? order.status : null;
    const effectiveStatus = shipmentStatus || orderStatus || "CONFIRMED";

    const milestoneSteps = [
      { key: "CONFIRMED", match: ["CONFIRMED", "PROCESSING", "PACKED", "LABEL_CREATED"], title: "Order Confirmed", desc: "Order validated & stock reserved" },
      { key: "PICKED_UP", match: ["PICKED_UP", "SHIPPED"], title: "Picked Up", desc: "Handed over to courier partner" },
      { key: "IN_TRANSIT", match: ["IN_TRANSIT"], title: "In Transit", desc: "Moving through logistics hub" },
      { key: "OUT_FOR_DELIVERY", match: ["OUT_FOR_DELIVERY"], title: "Out for Delivery", desc: "Courier on the way to destination" },
      { key: "DELIVERED", match: ["DELIVERED"], title: "Delivered", desc: "Package delivered to recipient" }
    ];

    let activeIndex = 0;
    milestoneSteps.forEach((step, idx) => {
      if (step.match.includes(effectiveStatus)) {
        activeIndex = idx;
      }
    });

    const events = shipment && Array.isArray(shipment.events) ? shipment.events : [];
    const items = order && Array.isArray(order.items) ? order.items : [];

    container.innerHTML = `
      <div style="background: #FFFFFF; border-radius: var(--radius-xl); border: 1px solid #E2E8F0; padding: 2.5rem; box-shadow: var(--shadow-md);">
        <div style="display: flex; justify-content: space-between; align-items: flex-start; padding-bottom: 1.5rem; border-bottom: 1px solid #E2E8F0; flex-wrap: wrap; gap: 1rem;">
          <div>
            <span class="section-pill" style="margin-bottom: 0.5rem;"><i class="bi bi-box-seam"></i> Live Telemetry</span>
            <h2 style="font-family: 'Outfit'; font-size: 1.6rem; font-weight: 800; color: #101B36;">
              Order ${UIState.escapeHTML(order ? order.orderNumber : `#${orderId}`)}
            </h2>
            <div style="font-size: 0.85rem; color: #64748B;">
              Placed: ${order && order.createdAt ? new Date(order.createdAt).toLocaleString() : "—"}
              ${shipment && shipment.trackingNumber ? ` • Tracking: <strong>${UIState.escapeHTML(shipment.trackingNumber)}</strong> (${UIState.escapeHTML(shipment.carrierName)})` : ""}
            </div>
          </div>

          <div style="text-align: right;">
            <div style="font-size: 0.85rem; color: #64748B;">Current Status</div>
            <div style="font-size: 1.15rem; font-weight: 800; color: ${effectiveStatus === "CANCELLED" || effectiveStatus === "DELIVERY_FAILED" ? "#DC2626" : "#059669"}; text-transform: uppercase;">
              ${UIState.escapeHTML(String(effectiveStatus).replace(/_/g, " "))}
            </div>
            ${shipment && shipment.estimatedDeliveryDate ? `<div style="font-size:0.78rem; color:#64748B;">Est. Delivery: ${new Date(shipment.estimatedDeliveryDate).toLocaleDateString()}</div>` : ""}
          </div>
        </div>

        <div style="padding: 2.5rem 1rem 2rem;">
          <div class="delivery-timeline-bar" style="display: grid; grid-template-columns: repeat(${milestoneSteps.length}, 1fr); gap: 1rem;">
            ${milestoneSteps.map((step, idx) => {
              const isPast = idx <= activeIndex && effectiveStatus !== "CANCELLED";
              const isCurrent = idx === activeIndex && effectiveStatus !== "CANCELLED";
              return `
                <div style="text-align: center;">
                  <div style="width: 44px; height: 44px; border-radius: 50%; margin: 0 auto 0.75rem; display: flex; align-items: center; justify-content: center; font-size: 1.1rem; background: ${isPast ? "var(--grad-primary)" : "#F1F5F9"}; color: ${isPast ? "#fff" : "#94A3B8"}; border: 2px solid ${isCurrent ? "#4569E8" : "transparent"};">
                    <i class="bi ${isPast ? "bi-check-lg" : "bi-circle"}"></i>
                  </div>
                  <div style="font-weight: 700; font-size: 0.88rem; color: ${isPast ? "#101B36" : "#94A3B8"}; margin-bottom: 0.25rem;">${step.title}</div>
                  <div style="font-size: 0.75rem; color: #64748B;">${step.desc}</div>
                </div>
              `;
            }).join("")}
          </div>
        </div>

        <div style="margin-top: 1.5rem; padding-top: 1.5rem; border-top: 1px solid #E2E8F0;">
          <h4 style="font-size: 1rem; font-weight: 700; color: #101B36; margin-bottom: 1rem;">Shipment Tracking Events</h4>
          ${events.length > 0 ? `
            <div style="display:flex; flex-direction:column; gap:0.75rem;">
              ${events.map(ev => `
                <div style="padding:0.85rem 1rem; background:#F8FAFC; border:1px solid #E2E8F0; border-radius:8px; display:flex; justify-content:space-between; gap:1rem; flex-wrap:wrap;">
                  <div>
                    <div style="font-weight:700; color:#0F172A;">${UIState.escapeHTML(ev.status)} — ${UIState.escapeHTML(ev.location)}</div>
                    <div style="font-size:0.84rem; color:#475569;">${UIState.escapeHTML(ev.description)}</div>
                  </div>
                  <div style="font-size:0.8rem; color:#64748B;">${ev.timestamp ? new Date(ev.timestamp).toLocaleString() : ""}</div>
                </div>
              `).join("")}
            </div>
          ` : `
            <div style="padding:1rem; background:#F8FAFC; border:1px solid #E2E8F0; border-radius:8px; color:#64748B; font-size:0.88rem;">
              ${orderStatus === "CANCELLED" ? "This order was cancelled." : "Shipment has not been dispatched yet by the administrator."}
            </div>
          `}
        </div>

        ${order ? `
          <div style="margin-top: 2rem; padding-top: 1.5rem; border-top: 1px solid #E2E8F0; display: grid; grid-template-columns: repeat(auto-fit, minmax(280px, 1fr)); gap: 1.5rem;">
            <div>
              <h4 style="font-size: 1rem; font-weight: 700; color: #101B36; margin-bottom: 0.75rem;">Delivery Address</h4>
              <div style="background: #F8FAFC; border-radius: 10px; padding: 1.25rem; font-size: 0.88rem; color: #475569; line-height: 1.6;">
                ${UIState.escapeHTML(order.deliveryAddressSnapshot || "Recorded on order")}
              </div>
            </div>
            <div>
              <h4 style="font-size: 1rem; font-weight: 700; color: #101B36; margin-bottom: 0.75rem;">Order & Payment Summary</h4>
              <div style="background: #F8FAFC; border-radius: 10px; padding: 1.25rem; font-size: 0.88rem; color: #475569;">
                <div style="display:flex; justify-content:space-between; margin-bottom:0.4rem;">
                  <span>Payment Method:</span><strong>${UIState.escapeHTML(order.paymentMethod)}</strong>
                </div>
                <div style="display:flex; justify-content:space-between; margin-bottom:0.4rem;">
                  <span>Payment Status:</span><strong>${UIState.escapeHTML(order.paymentStatus)}</strong>
                </div>
                <div style="display:flex; justify-content:space-between; margin-bottom:0.6rem;">
                  <span>Total Amount:</span><strong style="color:#4569E8;">${UIState.formatINR(order.totalAmount)}</strong>
                </div>
                <div style="border-top:1px dashed #CBD5E1; padding-top:0.5rem;">
                  ${items.map(i => `<div style="display:flex; justify-content:space-between; font-size:0.82rem;"><span>${UIState.escapeHTML(i.productName)} × ${Number(i.quantity)}</span><span>${UIState.formatINR(i.itemTotal)}</span></div>`).join("")}
                </div>
              </div>
            </div>
          </div>
        ` : ""}
      </div>
    `;
  }
};

window.TrackingPage = TrackingPage;
