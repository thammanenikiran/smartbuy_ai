/**
 * SMARTBUY AI - Product Catalogue Service
 * Interfaces with Java Spring Boot Product, Category, Brand, and Review endpoints.
 * Strictly uses real API endpoints without hardcoded product fallbacks.
 */

const ProductService = {
  _sortMap: {
    newest: "createdAt,desc",
    price_asc: "price,asc",
    price_desc: "price,desc",
    rating_desc: "averageRating,desc"
  },

  normalizeProduct(raw) {
    if (!raw || typeof raw !== "object") return null;
    const basePrice = Number(raw.price ?? 0);
    const effective = raw.effectivePrice !== undefined && raw.effectivePrice !== null
      ? Number(raw.effectivePrice)
      : basePrice;
    const discountPct = Number(raw.discountPercentage ?? raw.discountPercent ?? 0);
    const hasDiscount = discountPct > 0 || (effective < basePrice);

    let specs = null;
    if (raw.attributesJson && typeof raw.attributesJson === "string") {
      try {
        const parsed = JSON.parse(raw.attributesJson);
        if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
          specs = parsed;
        }
      } catch {
        specs = { Attributes: raw.attributesJson };
      }
    } else if (raw.specs && typeof raw.specs === "object") {
      specs = raw.specs;
    }

    const imageUrls = Array.isArray(raw.imageUrls) ? raw.imageUrls.filter(Boolean) : [];
    const primaryImage = raw.primaryImageUrl || imageUrls[0] || raw.image || "";

    return {
      ...raw,
      id: raw.id ?? raw.productId,
      productId: raw.productId ?? raw.id,
      sku: raw.sku || "",
      name: raw.name || "",
      description: raw.description || "",
      categoryId: raw.categoryId ?? null,
      categoryName: raw.categoryName || raw.category || "",
      category: raw.categoryName || raw.category || "",
      brandId: raw.brandId ?? null,
      brandName: raw.brandName || raw.brand || "",
      brand: raw.brandName || raw.brand || "",
      basePrice,
      price: effective,
      effectivePrice: effective,
      originalPrice: hasDiscount ? basePrice : null,
      discountPercentage: discountPct,
      discountPercent: Math.round(discountPct),
      stockQuantity: Number(raw.stockQuantity ?? raw.availableStock ?? 0),
      availableStock: Number(raw.availableStock ?? raw.stockQuantity ?? 0),
      inStock: raw.inStock !== undefined ? Boolean(raw.inStock) : Number(raw.availableStock ?? 0) > 0,
      rating: Number(raw.averageRating ?? raw.rating ?? 0),
      averageRating: Number(raw.averageRating ?? raw.rating ?? 0),
      reviewsCount: Number(raw.reviewCount ?? raw.reviewsCount ?? 0),
      reviewCount: Number(raw.reviewCount ?? raw.reviewsCount ?? 0),
      image: primaryImage,
      primaryImageUrl: primaryImage,
      imageUrls,
      additionalImages: imageUrls.slice(1),
      specs,
      attributesJson: raw.attributesJson || "",
      tags: raw.tags || ""
    };
  },

  _mapSort(sortKey) {
    if (!sortKey) return "createdAt,desc";
    if (sortKey.includes(",")) return sortKey;
    return this._sortMap[sortKey] || "createdAt,desc";
  },

  async getProducts(filterParams = {}) {
    const sort = this._mapSort(filterParams.sort);
    const page = Number(filterParams.page ?? 0);
    const size = Number(filterParams.size ?? 12);

    if (filterParams.search && filterParams.search.trim()) {
      const pageRes = await ApiService.get(API_CONFIG.ENDPOINTS.PRODUCTS.SEARCH, {
        query: filterParams.search.trim(),
        page,
        size,
        sort
      });
      const normalized = ApiService.normalizePage(pageRes);
      normalized.items = normalized.items.map(p => this.normalizeProduct(p)).filter(Boolean);
      normalized.content = normalized.items;
      return normalized;
    }

    const params = {
      page,
      size,
      sort,
      categoryId: filterParams.categoryId || (filterParams.category && /^\d+$/.test(String(filterParams.category)) ? filterParams.category : undefined),
      brandId: filterParams.brandId || undefined,
      minPrice: filterParams.minPrice !== undefined && filterParams.minPrice !== "" ? filterParams.minPrice : undefined,
      maxPrice: filterParams.maxPrice !== undefined && filterParams.maxPrice !== "" ? filterParams.maxPrice : undefined,
      minRating: filterParams.minRating !== undefined && filterParams.minRating !== "" ? filterParams.minRating : undefined,
      inStockOnly: filterParams.inStockOnly !== undefined ? Boolean(filterParams.inStockOnly) : Boolean(filterParams.inStock)
    };

    const pageRes = await ApiService.get(API_CONFIG.ENDPOINTS.PRODUCTS.LIST, params);
    const normalized = ApiService.normalizePage(pageRes);
    normalized.items = normalized.items.map(p => this.normalizeProduct(p)).filter(Boolean);
    normalized.content = normalized.items;
    return normalized;
  },

  async getProductById(productId) {
    if (!productId) throw new Error("Product ID is required.");
    const raw = await ApiService.get(API_CONFIG.ENDPOINTS.PRODUCTS.BY_ID(productId));
    return this.normalizeProduct(raw);
  },

  async getRelatedProducts(productId, limit = 6) {
    if (!productId) return [];
    const list = await ApiService.get(API_CONFIG.ENDPOINTS.PRODUCTS.RELATED(productId), { limit });
    return Array.isArray(list) ? list.map(p => this.normalizeProduct(p)).filter(Boolean) : [];
  },

  async getProductReviews(productId, page = 0, size = 10) {
    if (!productId) return ApiService.normalizePage([]);
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.PRODUCTS.REVIEWS(productId), { page, size });
    return ApiService.normalizePage(res);
  },

  async addProductReview(productId, rating, comment) {
    if (!productId) throw new Error("Product ID is required.");
    return await ApiService.post(API_CONFIG.ENDPOINTS.PRODUCTS.REVIEWS(productId), {
      rating: Number(rating),
      comment: comment ? comment.trim() : ""
    });
  },

  async getCategories() {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.CATEGORIES.LIST);
    return Array.isArray(res) ? res : [];
  },

  async getBrands() {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.BRANDS.LIST);
    return Array.isArray(res) ? res : [];
  },

  async getTrendingProducts(limit = 8) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.RECOMMENDATIONS.TRENDING, { limit });
    return Array.isArray(res) ? res.map(p => this.normalizeProduct(p)).filter(Boolean) : [];
  },

  async searchProducts(query, limit = 5) {
    if (!query || query.trim().length === 0) return [];
    const pageRes = await ApiService.get(API_CONFIG.ENDPOINTS.PRODUCTS.SEARCH, {
      query: query.trim(),
      page: 0,
      size: limit
    });
    const normalized = ApiService.normalizePage(pageRes);
    return normalized.items.map(p => this.normalizeProduct(p)).filter(Boolean);
  }
};

window.ProductService = ProductService;
