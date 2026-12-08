import http from "k6/http";
import { check, fail } from "k6";
import {
  BASE_URL,
  ADMIN_EMAIL,
  ADMIN_PASSWORD,
  USER_PASSWORD,
  POOL_SIZE,
  jsonHeaders,
  loginUser,
  registerCustomer,
  parseData,
  pooledEmail,
  pooledPhone,
} from "./lib/config.js";

export const options = {
  vus: 1,
  iterations: 1,
};

const SEED_CATEGORIES = [
  { name: "Laptops & Ultrabooks", description: "High performance developer laptops" },
  { name: "Wireless Audio", description: "ANC headphones and studio earbuds" },
  { name: "Smart Displays", description: "4K IPS monitors and OLED displays" },
  { name: "Peripherals", description: "Mechanical keyboards and precision mice" },
];

const SEED_BRANDS = [
  { name: "AeroTech", description: "Pro computing systems" },
  { name: "SoundPulse", description: "Studio acoustic hardware" },
  { name: "LuminaVision", description: "Display engineering" },
  { name: "KeyCraft", description: "Tactile input hardware" },
];

const SEED_PRODUCTS = [
  ["PERF-LAP-001", "AeroBook Pro 16 M-Series Laptop", 0, 0, 1499.00, 10, "laptop,ultrabook,workstation,developer", '{"ram":"32GB","storage":"1TB NVMe","cpu":"12-core"}'],
  ["PERF-LAP-002", "AeroBook Air 14Featherweight Laptop", 0, 0, 999.00, 5, "laptop,lightweight,travel,battery", '{"ram":"16GB","storage":"512GB NVMe","weight":"1.1kg"}'],
  ["PERF-LAP-003", "AeroStation Gaming 17 RTX Laptop", 0, 0, 1999.00, 8, "laptop,gaming,gpu,creator", '{"ram":"32GB","gpu":"RTX 4070","refresh":"165Hz"}'],
  ["PERF-LAP-004", "LuminaDev 15 Linux Edition Laptop", 0, 2, 1299.00, 0, "laptop,linux,developer,ssd", '{"ram":"32GB","os":"Ubuntu LTS","battery":"80Wh"}'],
  ["PERF-LAP-005", "AeroFlex 2-in-1 Touch Ultrabook", 0, 0, 1149.00, 12, "laptop,touch,stylus,convertible", '{"ram":"16GB","touch":"AMOLED","pen":"included"}'],
  ["PERF-AUD-001", "SoundPulse Studio ANC Over-Ear Headphones", 1, 1, 299.00, 15, "audio,anc,headphones,bluetooth", '{"driver":"45mm","battery":"40h","codec":"LDAC"}'],
  ["PERF-AUD-002", "SoundPulse Pro Wireless Earbuds", 1, 1, 179.00, 5, "audio,earbuds,anc,running", '{"ipx":"IPX5","battery":"28h","charging":"USB-C"}'],
  ["PERF-AUD-003", "SoundPulse Desktop DAC Amp Combo", 1, 1, 249.00, 0, "audio,dac,amplifier,studio", '{"sampleRate":"32bit/384kHz","output":"4.4mm balanced"}'],
  ["PERF-AUD-004", "AeroTech Spatial Gaming Headset", 1, 0, 149.00, 10, "audio,headset,gaming,low-latency", '{"wireless":"2.4GHz","mic":"detachable"}'],
  ["PERF-AUD-005", "SoundPulse Mini HiFi Soundbar", 1, 1, 229.00, 5, "audio,speaker,bluetooth,desk", '{"watts":"60W","inputs":"Optical,USB-C,BT5.3"}'],
  ["PERF-MON-001", "LuminaVision 27 4K IPS Creator Monitor", 2, 2, 549.00, 8, "monitor,4k,ips,usb-c,display", '{"resolution":"3840x2160","powerDelivery":"90W","srgb":"100%"}'],
  ["PERF-MON-002", "LuminaVision 34 Curved Ultrawide OLED", 2, 2, 899.00, 5, "monitor,ultrawide,oled,gaming", '{"refresh":"175Hz","response":"0.03ms","hdr":"TrueBlack400"}'],
  ["PERF-MON-003", "LuminaVision 24 Portable USB-C Display", 2, 2, 219.00, 0, "monitor,portable,travel,usb-c", '{"size":"15.6in","brightness":"400nits"}'],
  ["PERF-MON-004", "AeroTech 32 Dual-Mode Esports Display", 2, 0, 749.00, 6, "monitor,esports,240hz,4k", '{"mode":"4K 160Hz / 1080p 320Hz","stand":"ergo"}'],
  ["PERF-MON-005", "LuminaVision ColorMaster Calibrated 27", 2, 2, 629.00, 10, "monitor,calibration,photography,ips", '{"deltaE":"<1.0","hood":"magnetic"}'],
  ["PERF-PER-001", "KeyCraft 75 Gasket Mechanical Keyboard", 3, 3, 159.00, 5, "keyboard,mechanical,wireless,tactile", '{"switches":"Lubed Tactile","layout":"75%","gasket":"silicone"}'],
  ["PERF-PER-002", "KeyCraft Zero-Latency Ergonomic Mouse", 3, 3, 89.00, 10, "mouse,wireless,ergonomic,8k", '{"sensor":"PAW3395","weight":"54g"}'],
  ["PERF-PER-003", "AeroTech Thunderbolt 4 Docking Hub", 3, 0, 249.00, 0, "dock,thunderbolt,usb-c,workstation", '{"ports":"14","power":"98W host"}'],
  ["PERF-PER-004", "KeyCraft Low-Profile Office Keyboard", 3, 3, 119.00, 12, "keyboard,silent,office,bluetooth", '{"devices":"3-host","battery":"6-months"}'],
  ["PERF-PER-005", "KeyCraft Desk Studio Condenser Mic", 3, 3, 139.00, 8, "microphone,usb-c,streaming,desk", '{"pattern":"cardioid","gain":"hardware dial"}'],
  ["PERF-PER-006", "AeroTech GaN 140W Multi-Port Charger", 3, 0, 79.00, 10, "charger,gan,usb-c,travel", '{"ports":"3x USB-C, 1x USB-A","watts":"140W"}'],
  ["PERF-AUD-006", "SoundPulse Reference Open-Back Headphones", 1, 1, 349.00, 0, "audio,open-back,studio,hifi", '{"impedance":"120ohm","pads":"velour"}'],
  ["PERF-LAP-006", "LuminaDev ARM Cloudbook 14", 0, 2, 849.00, 15, "laptop,arm,cloud,battery", '{"battery":"22h","weight":"0.98kg"}'],
  ["PERF-PER-007", "KeyCraft Aluminum Monitor Riser Stand", 3, 3, 69.00, 0, "stand,desk,ergonomic,aluminum", '{"finish":"anodized","width":"54cm"}'],
];

export default function () {
  const adminSession = loginUser(ADMIN_EMAIL, ADMIN_PASSWORD);
  if (!adminSession || !adminSession.token) {
    fail(`Cannot authenticate perf admin (${ADMIN_EMAIL})`);
  }
  const adminToken = adminSession.token;

  // 1. Ensure categories exist
  let catRes = http.get(`${BASE_URL}/api/categories`, { headers: jsonHeaders(null) });
  let existingCats = parseData(catRes) || [];
  const categoryIds = [];
  for (const spec of SEED_CATEGORIES) {
    let match = existingCats.find((c) => c.name === spec.name);
    if (!match) {
      const created = http.post(`${BASE_URL}/api/admin/categories`, JSON.stringify(spec), {
        headers: jsonHeaders(adminToken),
      });
      if (created.status === 201 || created.status === 200) {
        match = parseData(created);
      }
    }
    if (match && match.id) categoryIds.push(match.id);
  }

  // 2. Ensure brands exist
  let brandRes = http.get(`${BASE_URL}/api/brands`, { headers: jsonHeaders(null) });
  let existingBrands = parseData(brandRes) || [];
  const brandIds = [];
  for (const spec of SEED_BRANDS) {
    let match = existingBrands.find((b) => b.name === spec.name);
    if (!match) {
      const created = http.post(`${BASE_URL}/api/admin/brands`, JSON.stringify(spec), {
        headers: jsonHeaders(adminToken),
      });
      if (created.status === 201 || created.status === 200) {
        match = parseData(created);
      }
    }
    if (match && match.id) brandIds.push(match.id);
  }

  // 3. Ensure catalog products exist with generous stock (so load tests don't drain out of stock prematurely)
  const listRes = http.get(`${BASE_URL}/api/products?page=0&size=100`, { headers: jsonHeaders(null) });
  const existingPage = parseData(listRes);
  const existingSkus = new Set(((existingPage && existingPage.content) || []).map((p) => p.sku));
  const productIds = ((existingPage && existingPage.content) || []).map((p) => p.id);

  for (const p of SEED_PRODUCTS) {
    const [sku, name, catIdx, brandIdx, price, disc, tags, attrs] = p;
    if (!existingSkus.has(sku) && categoryIds[catIdx] && brandIds[brandIdx]) {
      const payload = {
        sku,
        name,
        description: `${name} designed for high-throughput SmartBuy engineering and creative workloads.`,
        categoryId: categoryIds[catIdx],
        brandId: brandIds[brandIdx],
        price,
        discountPercentage: disc,
        initialStock: 50000,
        tags,
        attributesJson: attrs,
      };
      const created = http.post(`${BASE_URL}/api/admin/products`, JSON.stringify(payload), {
        headers: jsonHeaders(adminToken),
      });
      if (created.status === 201) {
        const createdProd = parseData(created);
        if (createdProd && createdProd.id) productIds.push(createdProd.id);
      }
    }
  }

  // Dedicated stock-controlled product strictly for concurrency & oversell tests
  if (!existingSkus.has("PERF-CONC-STOCK5") && categoryIds[0] && brandIds[0]) {
    const created = http.post(
      `${BASE_URL}/api/admin/products`,
      JSON.stringify({
        sku: "PERF-CONC-STOCK5",
        name: "Concurrency Lock Verification Unit",
        description: "Isolated stock-5 fixture for pessimistic write-lock testing",
        categoryId: categoryIds[0],
        brandId: brandIds[0],
        price: 499.00,
        discountPercentage: 0,
        initialStock: 5,
        tags: "concurrency,lock,test",
        attributesJson: '{"lock":"pessimistic"}',
      }),
      { headers: jsonHeaders(adminToken) }
    );
    check(created, { "concurrency product seeded": (r) => r.status === 201 });
  }

  // 4. Seed pooled customers, delivery addresses, interactions, and baseline orders for realistic recommendations/tracking
  for (let i = 0; i < POOL_SIZE; i++) {
    const email = pooledEmail(i);
    let session = loginUser(email, USER_PASSWORD);
    if (!session) {
      const reg = registerCustomer(`Perf Customer ${i}`, email, pooledPhone(i), USER_PASSWORD);
      check(reg, { [`customer ${i} registered`]: (r) => r.status === 201 || r.status === 409 });
      session = loginUser(email, USER_PASSWORD);
    }
    if (!session || !session.token) {
      fail(`Unable to login pooled customer ${email}`);
    }

    const addrList = http.get(`${BASE_URL}/api/customers/me/addresses`, {
      headers: jsonHeaders(session.token),
    });
    const addrs = parseData(addrList) || [];
    let addressId = addrs.length > 0 ? addrs[0].id : null;
    if (!addressId) {
      const createdAddr = http.post(
        `${BASE_URL}/api/customers/me/addresses`,
        JSON.stringify({
          recipientName: `Perf Customer ${i}`,
          phoneNumber: pooledPhone(i),
          addressLine1: `${100 + i} Benchmark Park`,
          addressLine2: "Tech Corridor",
          city: "Bengaluru",
          state: "Karnataka",
          postalCode: "560001",
          country: "India",
          addressType: "HOME",
          isDefault: true,
        }),
        { headers: jsonHeaders(session.token) }
      );
      const addrObj = parseData(createdAddr);
      if (addrObj) addressId = addrObj.id;
    }

    // Seed varied behavior history so collaborative & content recommendations compute realistic affinity graphs
    if (productIds.length >= 6) {
      for (let step = 0; step < 3; step++) {
        const pid = productIds[(i * 2 + step) % Math.min(productIds.length, 20)];
        http.get(`${BASE_URL}/api/products/${pid}`, { headers: jsonHeaders(session.token) });
      }
      if (i < 50) {
        const checkOrders = http.get(`${BASE_URL}/api/orders?page=0&size=5`, {
          headers: jsonHeaders(session.token),
        });
        const ordPage = parseData(checkOrders);
        let seededOrderId =
          ordPage && ordPage.content && ordPage.content.length > 0 ? ordPage.content[0].id : null;
        if (!seededOrderId && addressId) {
          const buyPid = productIds[i % Math.min(productIds.length, 15)];
          http.post(
            `${BASE_URL}/api/cart/items`,
            JSON.stringify({ productId: buyPid, quantity: 1 }),
            { headers: jsonHeaders(session.token) }
          );
          const placed = http.post(
            `${BASE_URL}/api/orders/checkout`,
            JSON.stringify({
              deliveryAddressId: addressId,
              paymentMethod: "COD",
              notes: "Seeded history order",
            }),
            { headers: jsonHeaders(session.token) }
          );
          const placedObj = parseData(placed);
          if (placedObj && placedObj.id) {
            seededOrderId = placedObj.id;
          }
        }
        if (seededOrderId) {
          const trackCheck = http.get(`${BASE_URL}/api/orders/${seededOrderId}/tracking`, {
            headers: jsonHeaders(session.token),
          });
          if (trackCheck.status === 404) {
            http.post(
              `${BASE_URL}/api/admin/shipments`,
              JSON.stringify({
                orderId: seededOrderId,
                carrierName: "SmartBuy Express",
                estimatedDeliveryDays: 3,
              }),
              { headers: jsonHeaders(adminToken) }
            );
          }
        }
      }
    }
  }

  console.log(
    JSON.stringify({
      event: "PERF_SEED_COMPLETE",
      categories: categoryIds.length,
      brands: brandIds.length,
      products: productIds.length,
      pooledCustomers: POOL_SIZE,
    })
  );
}
