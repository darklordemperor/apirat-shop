// Written by api-types.mjs. Do not change it by hand.

export interface CatalogService {
  readonly 'AutoReplyRepository.ResponseTime': {
    readonly answeredPercent?: number;
    readonly typicalMinutes?: number;
  };
  readonly 'PlatformCounts.Counts': {
    readonly chatReports?: number;
    readonly contentReports?: number;
    readonly mallApplications?: number;
    readonly newShops?: number;
    readonly products?: number;
    readonly shops?: number;
  };
  readonly 'ProductSearch.ShopName': { readonly id?: string; readonly name?: string };
  readonly 'ProductViewCounter.ViewedProduct': {
    readonly name?: string;
    readonly productId?: string;
    readonly slug?: string;
    readonly views?: number;
  };
  readonly 'SearchTerms.Missed': { readonly customers?: number; readonly term?: string };
  readonly 'ShopFollowerRepository.FollowedShop': {
    readonly id?: string;
    readonly mall?: boolean;
    readonly name?: string;
  };
  readonly 'ShopFrontRepository.NamedProduct': {
    readonly id?: string;
    readonly imageUrl?: string;
    readonly name?: string;
  };
  readonly 'ShopFrontRepository.VisibleGroup': {
    readonly id?: string;
    readonly name?: string;
    readonly products?: number;
  };
  readonly 'SitemapReader.ProductEntry': { readonly slug?: string; readonly updatedAt?: string };
  readonly 'SitemapReader.ShopEntry': { readonly id?: string; readonly updatedAt?: string };
  readonly 'SitemapReader.Sitemap': {
    readonly products?: readonly CatalogService['SitemapReader.ProductEntry'][];
    readonly shops?: readonly CatalogService['SitemapReader.ShopEntry'][];
  };
  readonly 'VariantLookup.SaleLimit': {
    readonly perCustomer?: number;
    readonly quantity?: number;
    readonly startsAt?: string;
  };
  readonly 'VariantLookup.VariantSnapshot': {
    readonly freeShippingFrom?: number;
    readonly imageUrl?: string;
    readonly mall?: boolean;
    readonly optionLabel?: string;
    readonly preorderShipsOn?: string;
    readonly price?: number;
    readonly productId?: string;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly regularPrice?: number;
    readonly saleLimit?: CatalogService['VariantLookup.SaleLimit'];
    readonly sellable?: boolean;
    readonly sellerKeycloakSub?: string;
    readonly shippingOptions?: readonly CatalogService['ShippingOption'][];
    readonly shopId?: string;
    readonly shopName?: string;
    readonly shopOpensOn?: string;
    readonly sku?: string;
    readonly variantId?: string;
    readonly weightGrams?: number;
  };
  readonly 'CountProductViewsUseCase.Summary': {
    readonly products?: readonly CatalogService['ProductViewCounter.ViewedProduct'][];
    readonly total?: number;
  };
  readonly ChatMessage: {
    readonly automatic?: boolean;
    readonly fromShop?: boolean;
    readonly id?: number;
    readonly pictureId?: string;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly sentAt?: string;
    readonly text?: string;
  };
  readonly 'ContentReport.Complaint': {
    readonly category?: 'FAKE' | 'PROHIBITED' | 'MISLEADING' | 'OFFENSIVE' | 'SPAM' | 'OTHER';
    readonly text?: string;
  };
  readonly Sale: {
    readonly claimed?: number;
    readonly endsAt?: string;
    readonly perCustomer?: number;
    readonly quantity?: number;
    readonly startsAt?: string;
  };
  readonly ShippingOption: {
    readonly baseFee?: number;
    readonly carrier?:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly extraKgFee?: number;
    readonly remoteExtra?: number;
    readonly upcountryExtra?: number;
  };
  readonly 'ShopFront.Group': {
    readonly id?: string;
    readonly name?: string;
    readonly productIds?: readonly string[];
  };
  readonly SizeChart: {
    readonly measures?: readonly string[];
    readonly rows?: readonly CatalogService['SizeChart.Row'][];
  };
  readonly 'SizeChart.Row': { readonly size?: string; readonly values?: readonly string[] };
  readonly Spec: { readonly name?: string; readonly value?: string };
  readonly SynonymGroup: { readonly id?: string; readonly words?: readonly string[] };
  readonly 'AdminCategoryController.CreateRequest': {
    readonly name: string;
    readonly parentId?: string;
    readonly slug: string;
  };
  readonly 'AdminCategoryController.DeleteRequest': {
    readonly moveProductsTo: string;
    readonly reason: string;
  };
  readonly 'AdminCategoryController.ManagedCategoryResponse': {
    readonly id?: string;
    readonly name?: string;
    readonly parentId?: string;
    readonly products?: number;
    readonly slug?: string;
  };
  readonly 'AdminCategoryController.MoveRequest': { readonly parentId?: string };
  readonly 'AdminCategoryController.RenameRequest': { readonly name: string };
  readonly 'AdminProductController.BlockRequest': {
    readonly blocked: boolean;
    readonly reason?: string;
  };
  readonly 'AdminProductController.DeleteRequest': { readonly reason: string };
  readonly 'AdminSearchController.SynonymsRequest': { readonly words: readonly string[] };
  readonly 'AutoReplyController.AutoReplyResponse': {
    readonly setting?: CatalogService['AutoReplyController.AutoReplySetting'];
  };
  readonly 'AutoReplyController.AutoReplySetting': {
    readonly closesAt: string;
    readonly openDays: readonly (
      'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'
    )[];
    readonly opensAt: string;
    readonly text: string;
  };
  readonly 'AutoReplyController.ResponseTimeResponse': {
    readonly responseTime?: CatalogService['AutoReplyRepository.ResponseTime'];
  };
  readonly 'BannerController.BannerRequest': {
    readonly endsAt?: string;
    readonly link: string;
    readonly startsAt: string;
    readonly title: string;
  };
  readonly 'BannerController.BannerResponse': {
    readonly id?: string;
    readonly imageUrl?: string;
    readonly link?: string;
    readonly title?: string;
  };
  readonly 'BannerController.ManagedBannerResponse': {
    readonly endsAt?: string;
    readonly id?: string;
    readonly imageUrl?: string;
    readonly link?: string;
    readonly startsAt?: string;
    readonly title?: string;
  };
  readonly 'CatalogResponses.CategoryResponse': {
    readonly id?: string;
    readonly name?: string;
    readonly parentId?: string;
    readonly slug?: string;
  };
  readonly 'CatalogResponses.HolidayResponse': {
    readonly closed?: boolean;
    readonly closedFrom?: string;
    readonly opensOn?: string;
  };
  readonly 'CatalogResponses.ManagedProductResponse': {
    readonly blocked?: boolean;
    readonly createdAt?: string;
    readonly draft?: boolean;
    readonly hidden?: boolean;
    readonly id?: string;
    readonly imageUrl?: string;
    readonly maxPrice?: number;
    readonly minPrice?: number;
    readonly name?: string;
    readonly onSale?: boolean;
    readonly publishAt?: string;
    readonly sellerBlocked?: boolean;
    readonly shopId?: string;
    readonly shopName?: string;
    readonly slug?: string;
    readonly variantCount?: number;
  };
  readonly 'CatalogResponses.OptionGroupResponse': {
    readonly name?: string;
    readonly values?: readonly string[];
  };
  readonly 'CatalogResponses.PageResponse CatalogResponses.ManagedProductResponse': {
    readonly approximate?: boolean;
    readonly items?: readonly CatalogService['CatalogResponses.ManagedProductResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'CatalogResponses.PageResponse CatalogResponses.ProductCardResponse': {
    readonly approximate?: boolean;
    readonly items?: readonly CatalogService['CatalogResponses.ProductCardResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'CatalogResponses.ProductCardResponse': {
    readonly id?: string;
    readonly imageUrl?: string;
    readonly mall?: boolean;
    readonly maxPrice?: number;
    readonly minPrice?: number;
    readonly name?: string;
    readonly onSale?: boolean;
    readonly preorderShipsOn?: string;
    readonly ratingAverage?: number;
    readonly ratingCount?: number;
    readonly regularMinPrice?: number;
    readonly sale?: CatalogService['CatalogResponses.RunningSale'];
    readonly shopId?: string;
    readonly shopName?: string;
    readonly slug?: string;
    readonly variantCount?: number;
  };
  readonly 'CatalogResponses.ProductDetailResponse': {
    readonly category?: CatalogService['CatalogResponses.CategoryResponse'];
    readonly description?: string;
    readonly id?: string;
    readonly imageUrl?: string;
    readonly moreImageUrls?: readonly string[];
    readonly name?: string;
    readonly optionGroups?: readonly CatalogService['CatalogResponses.OptionGroupResponse'][];
    readonly optionImageUrls?: Readonly<Record<string, string>>;
    readonly parentCategory?: CatalogService['CatalogResponses.CategoryResponse'];
    readonly preorderShipsOn?: string;
    readonly ratingAverage?: number;
    readonly ratingCount?: number;
    readonly sale?: CatalogService['CatalogResponses.RunningSale'];
    readonly shop?: CatalogService['CatalogResponses.ShopResponse'];
    readonly sizeChart?: CatalogService['SizeChart'];
    readonly slug?: string;
    readonly specs?: readonly CatalogService['Spec'][];
    readonly variants?: readonly CatalogService['CatalogResponses.VariantResponse'][];
    readonly videoUrl?: string;
  };
  readonly 'CatalogResponses.RunningSale': {
    readonly endsAt?: string;
    readonly left?: number;
    readonly perCustomer?: number;
    readonly quantity?: number;
  };
  readonly 'CatalogResponses.SellerProductResponse': {
    readonly blocked?: boolean;
    readonly categoryId?: string;
    readonly description?: string;
    readonly draft?: boolean;
    readonly hidden?: boolean;
    readonly id?: string;
    readonly imageUrl?: string;
    readonly moreImageUrls?: readonly string[];
    readonly name?: string;
    readonly optionGroups?: readonly CatalogService['CatalogResponses.OptionGroupResponse'][];
    readonly optionImageUrls?: Readonly<Record<string, string>>;
    readonly preorderShipsOn?: string;
    readonly publishAt?: string;
    readonly sale?: CatalogService['Sale'];
    readonly sizeChart?: CatalogService['SizeChart'];
    readonly slug?: string;
    readonly specs?: readonly CatalogService['Spec'][];
    readonly variants?: readonly CatalogService['CatalogResponses.SellerVariantResponse'][];
    readonly version?: number;
    readonly videoUrl?: string;
    readonly weightGrams?: number;
  };
  readonly 'CatalogResponses.SellerVariantResponse': {
    readonly id?: string;
    readonly optionValues?: readonly string[];
    readonly price?: number;
    readonly salePrice?: number;
    readonly sku?: string;
  };
  readonly 'CatalogResponses.ShopResponse': {
    readonly createdAt?: string;
    readonly description?: string;
    readonly followers?: number;
    readonly freeShippingFrom?: number;
    readonly holiday?: CatalogService['CatalogResponses.HolidayResponse'];
    readonly id?: string;
    readonly mall?: boolean;
    readonly name?: string;
    readonly shippingOptions?: readonly CatalogService['ShippingOption'][];
  };
  readonly 'CatalogResponses.SuggestedProduct': {
    readonly id?: string;
    readonly imageUrl?: string;
    readonly name?: string;
    readonly slug?: string;
  };
  readonly 'CatalogResponses.SuggestionsResponse': {
    readonly categories?: readonly CatalogService['CatalogResponses.CategoryResponse'][];
    readonly products?: readonly CatalogService['CatalogResponses.SuggestedProduct'][];
    readonly shops?: readonly CatalogService['ProductSearch.ShopName'][];
  };
  readonly 'CatalogResponses.VariantResponse': {
    readonly id?: string;
    readonly optionValues?: readonly string[];
    readonly price?: number;
    readonly regularPrice?: number;
    readonly sku?: string;
  };
  readonly 'ChatController.ConversationPageResponse': {
    readonly items?: readonly CatalogService['ChatController.ConversationResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'ChatController.ConversationResponse': {
    readonly id?: string;
    readonly lastFromShop?: boolean;
    readonly lastMessageAt?: string;
    readonly lastText?: string;
    readonly name?: string;
    readonly shopId?: string;
    readonly unread?: number;
  };
  readonly 'ChatController.MessageRequest': { readonly productId?: string; readonly text: string };
  readonly 'ChatController.ReadRequest': { readonly until: number };
  readonly 'ChatController.ReportRequest': { readonly reason: string };
  readonly 'ChatController.ThreadResponse': {
    readonly closedByAdmin?: boolean;
    readonly messages?: readonly CatalogService['ChatMessage'][];
    readonly name?: string;
    readonly open?: boolean;
    readonly otherReadId?: number;
    readonly reported?: boolean;
  };
  readonly 'ChatReportController.DecisionRequest': {
    readonly closeChat: boolean;
    readonly reason: string;
  };
  readonly 'ChatReportController.ReportPageResponse': {
    readonly items?: readonly CatalogService['ChatReportController.ReportResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'ChatReportController.ReportResponse': {
    readonly byShop?: boolean;
    readonly createdAt?: string;
    readonly customerName?: string;
    readonly id?: string;
    readonly reason?: string;
    readonly shopName?: string;
  };
  readonly 'ContentReportController.DecisionRequest': {
    readonly productId: string;
    readonly questionId?: string;
    readonly reason: string;
    readonly remove: boolean;
    readonly reviewId?: string;
  };
  readonly 'ContentReportController.ReportPageResponse': {
    readonly items?: readonly CatalogService['ContentReportController.ReportResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'ContentReportController.ReportRequest': {
    readonly category: 'FAKE' | 'PROHIBITED' | 'MISLEADING' | 'OFFENSIVE' | 'SPAM' | 'OTHER';
    readonly questionId?: string;
    readonly reviewId?: string;
    readonly text?: string;
  };
  readonly 'ContentReportController.ReportResponse': {
    readonly complaints?: readonly CatalogService['ContentReport.Complaint'][];
    readonly firstReportedAt?: string;
    readonly productId?: string;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly question?: CatalogService['QuestionController.QuestionResponse'];
    readonly reports?: number;
    readonly review?: CatalogService['ReviewController.ReviewResponse'];
    readonly shopName?: string;
  };
  readonly 'MallApplicationController.AdminMallApplicationResponse': {
    readonly application?: CatalogService['MallApplicationController.MallApplicationResponse'];
    readonly shopDescription?: string;
    readonly shopId?: string;
    readonly shopName?: string;
  };
  readonly 'MallApplicationController.ApplyRequest': { readonly statement: string };
  readonly 'MallApplicationController.MallApplicationResponse': {
    readonly createdAt?: string;
    readonly decidedAt?: string;
    readonly decisionReason?: string;
    readonly id?: string;
    readonly statement?: string;
    readonly status?: 'PENDING' | 'APPROVED' | 'REJECTED' | 'REVOKED';
  };
  readonly 'MallApplicationController.ReasonRequest': { readonly reason: string };
  readonly 'PopularSearchController.SearchRequest': { readonly q: string };
  readonly 'ProductPriceController.PriceChangeRequest': {
    readonly productId: string;
    readonly variants: readonly CatalogService['ProductPriceController.VariantPrice'][];
    readonly version: number;
  };
  readonly 'ProductPriceController.PriceChangeResponse': {
    readonly code?: string;
    readonly productId?: string;
  };
  readonly 'ProductPriceController.PricePageResponse': {
    readonly items?: readonly CatalogService['ProductPriceController.PricedProductResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'ProductPriceController.PricedProductResponse': {
    readonly id?: string;
    readonly imageUrl?: string;
    readonly name?: string;
    readonly variants?: readonly CatalogService['CatalogResponses.SellerVariantResponse'][];
    readonly version?: number;
  };
  readonly 'ProductPriceController.VariantPrice': { readonly id: string; readonly price: number };
  readonly 'ProductVideoController.VideoResponse': { readonly videoUrl?: string };
  readonly 'QuestionController.AnswerRequest': { readonly text: string };
  readonly 'QuestionController.AskRequest': { readonly text: string };
  readonly 'QuestionController.QuestionPageResponse': {
    readonly items?: readonly CatalogService['QuestionController.QuestionResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'QuestionController.QuestionResponse': {
    readonly answer?: string;
    readonly answeredAt?: string;
    readonly askedAt?: string;
    readonly customerName?: string;
    readonly id?: string;
    readonly text?: string;
  };
  readonly 'QuestionController.ShopQuestionPageResponse': {
    readonly items?: readonly CatalogService['QuestionController.ShopQuestionResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'QuestionController.ShopQuestionResponse': {
    readonly productId?: string;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly question?: CatalogService['QuestionController.QuestionResponse'];
  };
  readonly 'ReviewController.DeleteReviewRequest': { readonly reason: string };
  readonly 'ReviewController.OwnReviewResponse': {
    readonly allowed?: boolean;
    readonly helpfulIds?: readonly string[];
    readonly review?: CatalogService['ReviewController.ReviewResponse'];
  };
  readonly 'ReviewController.ReviewPageResponse': {
    readonly items?: readonly CatalogService['ReviewController.ReviewResponse'][];
    readonly page?: number;
    readonly pictureCount?: number;
    readonly size?: number;
    readonly starCounts?: readonly number[];
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'ReviewController.ReviewRequest': { readonly stars: number; readonly text?: string };
  readonly 'ReviewController.ReviewResponse': {
    readonly createdAt?: string;
    readonly helpfulCount?: number;
    readonly id?: string;
    readonly imageUrls?: readonly string[];
    readonly reviewerName?: string;
    readonly sellerRepliedAt?: string;
    readonly sellerReply?: string;
    readonly stars?: number;
    readonly text?: string;
    readonly updatedAt?: string;
  };
  readonly 'SellerCatalogController.HiddenRequest': {
    readonly hidden: boolean;
    readonly publishAt?: string;
  };
  readonly 'SellerCatalogController.HolidayRequest': {
    readonly closedFrom: string;
    readonly opensOn: string;
  };
  readonly 'SellerCatalogController.OptionGroupRequest': {
    readonly name: string;
    readonly values: readonly string[];
  };
  readonly 'SellerCatalogController.PictureResponse': { readonly imageUrl?: string };
  readonly 'SellerCatalogController.ProductRequest': {
    readonly categoryId: string;
    readonly description: string;
    readonly name: string;
    readonly optionGroups: readonly CatalogService['SellerCatalogController.OptionGroupRequest'][];
    readonly preorderShipsOn?: string;
    readonly sale?: CatalogService['SellerCatalogController.SaleRequest'];
    readonly sizeChart?: CatalogService['SellerCatalogController.SizeChartRequest'];
    readonly specs?: readonly CatalogService['SellerCatalogController.SpecRequest'][];
    readonly variants: readonly CatalogService['SellerCatalogController.VariantRequest'][];
    readonly weightGrams?: number;
  };
  readonly 'SellerCatalogController.SaleRequest': {
    readonly endsAt: string;
    readonly perCustomer?: number;
    readonly quantity?: number;
    readonly startsAt: string;
  };
  readonly 'SellerCatalogController.ShippingOptionRequest': {
    readonly baseFee: number;
    readonly carrier:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly extraKgFee: number;
    readonly remoteExtra: number;
    readonly upcountryExtra: number;
  };
  readonly 'SellerCatalogController.ShopProfileRequest': {
    readonly description: string;
    readonly name: string;
  };
  readonly 'SellerCatalogController.SizeChartRequest': {
    readonly measures: readonly string[];
    readonly rows: readonly CatalogService['SellerCatalogController.SizeRequest'][];
  };
  readonly 'SellerCatalogController.SizeRequest': {
    readonly size: string;
    readonly values: readonly string[];
  };
  readonly 'SellerCatalogController.SpecRequest': { readonly name: string; readonly value: string };
  readonly 'SellerCatalogController.UpdateProductRequest': {
    readonly product: CatalogService['SellerCatalogController.ProductRequest'];
    readonly version: number;
  };
  readonly 'SellerCatalogController.UpdateShopRequest': {
    readonly freeShippingFrom?: number;
    readonly shippingOptions: readonly CatalogService['SellerCatalogController.ShippingOptionRequest'][];
  };
  readonly 'SellerCatalogController.VariantNameResponse': {
    readonly optionLabel?: string;
    readonly productId?: string;
    readonly productName?: string;
    readonly variantId?: string;
  };
  readonly 'SellerCatalogController.VariantRequest': {
    readonly optionValues: readonly string[];
    readonly price: number;
    readonly salePrice?: number;
    readonly sku: string;
  };
  readonly 'SellerReviewController.ReplyRequest': { readonly text: string };
  readonly 'SellerReviewController.ShopReviewPageResponse': {
    readonly items?: readonly CatalogService['SellerReviewController.ShopReviewResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'SellerReviewController.ShopReviewResponse': {
    readonly productName?: string;
    readonly productSlug?: string;
    readonly review?: CatalogService['ReviewController.ReviewResponse'];
  };
  readonly 'ShopFrontController.ArrangeRequest': {
    readonly featuredProductIds: readonly string[];
    readonly groups: readonly CatalogService['ShopFrontController.GroupRequest'][];
  };
  readonly 'ShopFrontController.EditedFrontResponse': {
    readonly coverUrl?: string;
    readonly featuredProductIds?: readonly string[];
    readonly groups?: readonly CatalogService['ShopFront.Group'][];
    readonly products?: readonly CatalogService['ShopFrontRepository.NamedProduct'][];
  };
  readonly 'ShopFrontController.GroupRequest': {
    readonly id?: string;
    readonly name: string;
    readonly productIds: readonly string[];
  };
  readonly 'ShopFrontController.QuickReplies': { readonly texts: readonly string[] };
  readonly 'ShopFrontController.ShopFrontResponse': {
    readonly coverUrl?: string;
    readonly featured?: readonly CatalogService['CatalogResponses.ProductCardResponse'][];
    readonly groups?: readonly CatalogService['ShopFrontRepository.VisibleGroup'][];
  };
  readonly 'ProductCsvController.ImportError': {
    readonly code?: string;
    readonly field?: string;
    readonly line?: number;
    readonly product?: string;
  };
  readonly 'ProductCsvController.ImportResponse': {
    readonly created?: number;
    readonly errors?: readonly CatalogService['ProductCsvController.ImportError'][];
    readonly unchanged?: number;
    readonly updated?: number;
  };
  readonly 'DeadLetterInbox.DeadLetter': {
    readonly error?: string;
    readonly failedAt?: string;
    readonly id?: string;
    readonly messageKey?: string;
    readonly topic?: string;
  };
  readonly 'JdbcAdminActionLog.Entry': {
    readonly action?: string;
    readonly adminName?: string;
    readonly at?: string;
    readonly id?: string;
    readonly reason?: string;
    readonly targetId?: string;
    readonly targetName?: string;
  };
  readonly 'AdminActionController.EntryPage': {
    readonly items?: readonly CatalogService['JdbcAdminActionLog.Entry'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
}

export interface InventoryService {
  readonly StockMovement: {
    readonly actorName?: string;
    readonly change?: number;
    readonly changedAt?: string;
    readonly onHandAfter?: number;
    readonly orderId?: string;
    readonly reason?: 'OPENED' | 'COUNTED' | 'SOLD' | 'CANCELLED' | 'RETURNED';
    readonly variantId?: string;
  };
  readonly 'InventoryController.AvailabilityResponse': {
    readonly available?: number;
    readonly variantId?: string;
  };
  readonly 'InventoryController.LowStockSetting': { readonly units?: number };
  readonly 'InventoryController.MovementPageResponse': {
    readonly items?: readonly InventoryService['StockMovement'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'InventoryController.ProductTotalResponse': {
    readonly available?: number;
    readonly productId?: string;
  };
  readonly 'InventoryController.SetStockRequest': {
    readonly expectedOnHand: number;
    readonly onHand: number;
  };
  readonly 'InventoryController.StockChangeRequest': {
    readonly expectedOnHand: number;
    readonly onHand: number;
    readonly variantId: string;
  };
  readonly 'InventoryController.StockChangeResponse': {
    readonly code?: string;
    readonly variantId?: string;
  };
  readonly 'InventoryController.StockResponse': {
    readonly available?: number;
    readonly onHand?: number;
    readonly reserved?: number;
    readonly variantId?: string;
  };
  readonly 'BookDifferenceController.SettleRequest': { readonly note?: string };
  readonly 'JdbcBookDifferences.StoredDifference': {
    readonly checkoutId?: string;
    readonly expected?: string;
    readonly found?: string;
    readonly foundAt?: string;
    readonly id?: string;
    readonly kind?: string;
    readonly referenceId?: string;
  };
  readonly 'DeadLetterInbox.DeadLetter': {
    readonly error?: string;
    readonly failedAt?: string;
    readonly id?: string;
    readonly messageKey?: string;
    readonly topic?: string;
  };
}

export interface MockPaymentService {
  readonly WalletEntry: {
    readonly amount?: number;
    readonly balanceAfter?: number;
    readonly commission?: number;
    readonly createdAt?: string;
    readonly kind?: 'TOP_UP' | 'PAYMENT' | 'REFUND' | 'SALE' | 'WITHDRAWAL' | 'FORFEITED';
    readonly referenceId?: string;
  };
  readonly 'PaymentController.ChargeRequest': {
    readonly outcome: 'SUCCESS' | 'FAILURE' | 'TIMEOUT';
  };
  readonly 'PaymentController.PaymentResponse': {
    readonly amount?: number;
    readonly checkoutId?: string;
    readonly expiresAt?: string;
    readonly fromWallet?: boolean;
    readonly id?: string;
    readonly refundedAmount?: number;
    readonly status?:
      | 'PENDING'
      | 'PROCESSING'
      | 'SUCCEEDED'
      | 'FAILED'
      | 'CANCELLED'
      | 'PARTIALLY_REFUNDED'
      | 'REFUNDED';
  };
  readonly 'PaymentController.RefundResponse': {
    readonly amount?: number;
    readonly id?: string;
    readonly orderId?: string;
    readonly status?: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED';
  };
  readonly 'WalletController.BalanceResponse': { readonly balance?: number };
  readonly 'WalletController.EntryPageResponse': {
    readonly items?: readonly MockPaymentService['WalletEntry'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'WalletController.TopUpRequest': {
    readonly amount: number;
    readonly outcome: 'SUCCESS' | 'FAILURE' | 'TIMEOUT';
  };
  readonly 'WalletController.TransferResponse': {
    readonly amount?: number;
    readonly id?: string;
    readonly outcome?: 'SUCCESS' | 'FAILURE' | 'TIMEOUT';
  };
  readonly 'WalletController.WithdrawalRequest': {
    readonly amount: number;
    readonly outcome: 'SUCCESS' | 'FAILURE' | 'TIMEOUT';
  };
  readonly 'BookDifferenceController.SettleRequest': { readonly note?: string };
  readonly 'JdbcBookDifferences.StoredDifference': {
    readonly checkoutId?: string;
    readonly expected?: string;
    readonly found?: string;
    readonly foundAt?: string;
    readonly id?: string;
    readonly kind?: string;
    readonly referenceId?: string;
  };
  readonly 'DeadLetterInbox.DeadLetter': {
    readonly error?: string;
    readonly failedAt?: string;
    readonly id?: string;
    readonly messageKey?: string;
    readonly topic?: string;
  };
}

export interface OrderService {
  readonly 'PlatformReport.ShopSales': {
    readonly name?: string;
    readonly orders?: number;
    readonly sales?: number;
    readonly shopId?: string;
  };
  readonly 'PointsRepository.Entry': {
    readonly at?: string;
    readonly expiresAt?: string;
    readonly kind?: 'EARNED' | 'RETURNED' | 'USED' | 'EXPIRED';
    readonly orderId?: string;
    readonly points?: number;
  };
  readonly 'PointsRepository.Expiring': { readonly at?: string; readonly points?: number };
  readonly 'SalesReport.Day': {
    readonly date?: string;
    readonly orders?: number;
    readonly sales?: number;
  };
  readonly 'SalesReport.OrderRow': {
    readonly createdAt?: string;
    readonly discountByShop?: boolean;
    readonly id?: string;
    readonly pointsDiscount?: number;
    readonly productDiscount?: number;
    readonly products?: string;
    readonly refund?: number;
    readonly refundStatus?: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED';
    readonly shippingDiscount?: number;
    readonly shippingFee?: number;
    readonly status?:
      | 'PENDING_STOCK'
      | 'PENDING_PAYMENT'
      | 'PAID'
      | 'SHIPPED'
      | 'EXCHANGE_REQUESTED'
      | 'EXCHANGE_ACCEPTED'
      | 'RETURN_REQUESTED'
      | 'RETURN_DISPUTED'
      | 'RETURNED'
      | 'COMPLETED'
      | 'CANCELLED';
    readonly subtotal?: number;
    readonly total?: number;
    readonly units?: number;
  };
  readonly 'SalesReport.ProductInterest': {
    readonly bought?: number;
    readonly carted?: number;
    readonly productId?: string;
  };
  readonly 'SalesReport.ProductSales': {
    readonly name?: string;
    readonly productId?: string;
    readonly slug?: string;
    readonly units?: number;
  };
  readonly 'SellerEarnings.Earnings': {
    readonly commission?: number;
    readonly sellerAmount?: number;
  };
  readonly 'LoyaltyPoints.Account': {
    readonly balance?: number;
    readonly entries?: readonly OrderService['PointsRepository.Entry'][];
    readonly expiring?: OrderService['PointsRepository.Expiring'];
  };
  readonly 'PlatformOverviewUseCase.Overview': {
    readonly bestShops?: readonly OrderService['PlatformReport.ShopSales'][];
    readonly days?: readonly OrderService['SalesReport.Day'][];
    readonly disputedReturns?: number;
  };
  readonly 'SellerSalesUseCase.Interest': {
    readonly products?: readonly OrderService['SalesReport.ProductInterest'][];
    readonly total?: OrderService['SalesReport.ProductInterest'];
  };
  readonly 'SellerSalesUseCase.Summary': {
    readonly bestSellers?: readonly OrderService['SalesReport.ProductSales'][];
    readonly days?: readonly OrderService['SalesReport.Day'][];
  };
  readonly Cash: { readonly collectedAt?: string };
  readonly 'CouponSelection.Removed': {
    readonly code?: string;
    readonly reason?:
      | 'NOT_FOUND'
      | 'INACTIVE'
      | 'NOT_STARTED'
      | 'EXPIRED'
      | 'USED_UP'
      | 'CUSTOMER_LIMIT'
      | 'OTHER_SHOP'
      | 'MALL_ONLY'
      | 'TIER_REQUIRED'
      | 'QUOTA_USED_UP'
      | 'MIN_SPEND'
      | 'NOTHING_TO_DISCOUNT'
      | 'SAME_TYPE'
      | 'OTHER_ISSUER';
  };
  readonly Delivery: {
    readonly carrier?:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly shipsOn?: string;
    readonly weightGrams?: number;
  };
  readonly Exchange: {
    readonly id?: string;
    readonly quantity?: number;
    readonly reason?: string;
    readonly refusal?: string;
    readonly replacementOptionLabel?: string;
    readonly replacementSku?: string;
    readonly replacementVariantId?: string;
    readonly requestedAt?: string;
    readonly shipment?: OrderService['Shipment'];
    readonly status?:
      'REQUESTED' | 'ACCEPTED' | 'SHIPPED' | 'REFUSED' | 'SOLD_OUT' | 'EXPIRED' | 'WITHDRAWN';
    readonly stockReserved?: boolean;
    readonly variantId?: string;
  };
  readonly Gift: { readonly hidePrices?: boolean; readonly message?: string };
  readonly OrderItem: {
    readonly bundleId?: string;
    readonly discount?: number;
    readonly imageUrl?: string;
    readonly optionLabel?: string;
    readonly productId?: string;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly quantity?: number;
    readonly sku?: string;
    readonly unitPrice?: number;
    readonly variantId?: string;
  };
  readonly 'PricedLine.BundleShare': {
    readonly bundleId?: string;
    readonly discount?: number;
    readonly name?: string;
  };
  readonly ReturnItem: {
    readonly quantity?: number;
    readonly restocked?: number;
    readonly variantId?: string;
  };
  readonly Shipment: {
    readonly carrier?:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly progress?: readonly OrderService['Shipment.Reached'][];
    readonly trackingNumber?: string;
  };
  readonly 'Shipment.Reached': {
    readonly at?: string;
    readonly step?: 'PICKED_UP' | 'SORTED' | 'OUT_FOR_DELIVERY' | 'DELIVERED';
  };
  readonly ShippingAddress: {
    readonly address?: string;
    readonly phone?: string;
    readonly recipientName?: string;
  };
  readonly 'AdminBooksController.SentResponse': { readonly checkouts?: number };
  readonly 'AdminReturnController.DecisionRequest': {
    readonly reason: string;
    readonly refund: boolean;
  };
  readonly 'BundleController.BundleRequest': {
    readonly expiresAt: string;
    readonly kind: 'QUANTITY' | 'SET';
    readonly minQuantity?: number;
    readonly name: string;
    readonly percent: number;
    readonly productIds: readonly string[];
    readonly startsAt?: string;
  };
  readonly 'BundleController.BundleResponse': {
    readonly expiresAt?: string;
    readonly id?: string;
    readonly kind?: 'QUANTITY' | 'SET';
    readonly minQuantity?: number;
    readonly name?: string;
    readonly percent?: number;
    readonly productIds?: readonly string[];
    readonly startsAt?: string;
  };
  readonly 'BundleController.ManagedBundleResponse': {
    readonly active?: boolean;
    readonly bundle?: OrderService['BundleController.BundleResponse'];
    readonly discount?: number;
    readonly orders?: number;
  };
  readonly 'CartController.AddItemRequest': {
    readonly quantity: number;
    readonly variantId: string;
  };
  readonly 'CartController.CartItemResponse': {
    readonly available?: number;
    readonly imageUrl?: string;
    readonly lineTotal?: number;
    readonly optionLabel?: string;
    readonly preorderShipsOn?: string;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly quantity?: number;
    readonly regularPrice?: number;
    readonly sellable?: boolean;
    readonly unitPrice?: number;
    readonly variantId?: string;
  };
  readonly 'CartController.CartResponse': {
    readonly shops?: readonly OrderService['CartController.CartShopResponse'][];
  };
  readonly 'CartController.CartShopResponse': {
    readonly freeShippingFrom?: number;
    readonly items?: readonly OrderService['CartController.CartItemResponse'][];
    readonly mall?: boolean;
    readonly opensOn?: string;
    readonly shopId?: string;
    readonly shopName?: string;
  };
  readonly 'CartController.SetQuantityRequest': { readonly quantity: number };
  readonly 'CheckoutController.AppliedCoupon': {
    readonly code?: string;
    readonly discount?: number;
    readonly issuer?: 'PLATFORM' | 'SHOP';
    readonly replacement?: boolean;
    readonly type?: 'PRODUCT' | 'SHIPPING';
  };
  readonly 'CheckoutController.BundleHintResponse': {
    readonly kind?: 'QUANTITY' | 'SET';
    readonly missing?: number;
    readonly name?: string;
    readonly percent?: number;
    readonly shopId?: string;
  };
  readonly 'CheckoutController.CarrierFee': {
    readonly carrier?:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly fee?: number;
  };
  readonly 'CheckoutController.CheckoutRequest': {
    readonly address: string;
    readonly apart?: readonly string[];
    readonly carriers?: Readonly<
      Record<
        string,
        'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP'
      >
    >;
    readonly cashOnDelivery?: boolean;
    readonly couponCodes?: readonly string[];
    readonly expectedTotal: number;
    readonly gift?: OrderService['CheckoutController.GiftRequest'];
    readonly phone: string;
    readonly postalCode: string;
    readonly recipientName: string;
    readonly usePoints?: boolean;
    readonly variantIds: readonly string[];
  };
  readonly 'CheckoutController.CheckoutResponse': {
    readonly address?: string;
    readonly cancelReason?:
      | 'OUT_OF_STOCK'
      | 'STOCK_TIMEOUT'
      | 'PAYMENT_FAILED'
      | 'PAYMENT_EXPIRED'
      | 'CUSTOMER_CANCELLED'
      | 'NOT_SHIPPED'
      | 'NOT_ACCEPTED'
      | 'SELLER_BLOCKED';
    readonly cashOnDelivery?: boolean;
    readonly createdAt?: string;
    readonly grandTotal?: number;
    readonly id?: string;
    readonly merchandiseTotal?: number;
    readonly orders?: readonly OrderService['OrderResponse'][];
    readonly paymentExpiresAt?: string;
    readonly phone?: string;
    readonly pointsDiscount?: number;
    readonly productDiscount?: number;
    readonly recipientName?: string;
    readonly shippingDiscount?: number;
    readonly shippingTotal?: number;
    readonly status?:
      | 'PENDING_STOCK'
      | 'PENDING_PAYMENT'
      | 'PAID'
      | 'SHIPPED'
      | 'EXCHANGE_REQUESTED'
      | 'EXCHANGE_ACCEPTED'
      | 'RETURN_REQUESTED'
      | 'RETURN_DISPUTED'
      | 'RETURNED'
      | 'COMPLETED'
      | 'CANCELLED';
  };
  readonly 'CheckoutController.GiftRequest': {
    readonly hidePrices?: boolean;
    readonly message?: string;
  };
  readonly 'CheckoutController.ParcelChoice': {
    readonly apart?: boolean;
    readonly feeApart?: number;
    readonly feeTogether?: number;
  };
  readonly 'CheckoutController.PointsPreview': {
    readonly balance?: number;
    readonly earned?: number;
    readonly usable?: number;
  };
  readonly 'CheckoutController.PreviewRequest': {
    readonly apart?: readonly string[];
    readonly carriers?: Readonly<
      Record<
        string,
        'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP'
      >
    >;
    readonly couponCodes?: readonly string[];
    readonly postalCode?: string;
    readonly usePoints?: boolean;
    readonly variantIds: readonly string[];
  };
  readonly 'CheckoutController.PreviewResponse': {
    readonly appliedCoupons?: readonly OrderService['CheckoutController.AppliedCoupon'][];
    readonly bundleHints?: readonly OrderService['CheckoutController.BundleHintResponse'][];
    readonly bundles?: readonly OrderService['PricedLine.BundleShare'][];
    readonly cashRefusal?: 'TOO_EXPENSIVE' | 'PARCELS_NOT_ACCEPTED';
    readonly grandTotal?: number;
    readonly merchandiseTotal?: number;
    readonly points?: OrderService['CheckoutController.PointsPreview'];
    readonly pointsDiscount?: number;
    readonly productDiscount?: number;
    readonly removedCoupons?: readonly OrderService['CouponSelection.Removed'][];
    readonly shippingDiscount?: number;
    readonly shippingTotal?: number;
    readonly shops?: readonly OrderService['CheckoutController.ShopPreview'][];
  };
  readonly 'CheckoutController.ShopPreview': {
    readonly carrier?:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly carriers?: readonly OrderService['CheckoutController.CarrierFee'][];
    readonly parcels?: OrderService['CheckoutController.ParcelChoice'];
    readonly productDiscount?: number;
    readonly shippingDiscount?: number;
    readonly shippingFee?: number;
    readonly shipsOn?: string;
    readonly shopId?: string;
    readonly shopName?: string;
    readonly subtotal?: number;
    readonly total?: number;
    readonly weightGrams?: number;
  };
  readonly 'CheckoutController.UsableCoupon': {
    readonly coupon?: OrderService['CouponController.CouponResponse'];
    readonly discount?: number;
  };
  readonly 'CouponController.ActiveRequest': { readonly active: boolean };
  readonly 'CouponController.CollectedCouponResponse': {
    readonly coupon?: OrderService['CouponController.CouponResponse'];
    readonly rejection?:
      | 'NOT_FOUND'
      | 'INACTIVE'
      | 'NOT_STARTED'
      | 'EXPIRED'
      | 'USED_UP'
      | 'CUSTOMER_LIMIT'
      | 'OTHER_SHOP'
      | 'MALL_ONLY'
      | 'TIER_REQUIRED'
      | 'QUOTA_USED_UP'
      | 'MIN_SPEND'
      | 'NOTHING_TO_DISCOUNT'
      | 'SAME_TYPE'
      | 'OTHER_ISSUER';
  };
  readonly 'CouponController.CouponResponse': {
    readonly code?: string;
    readonly discountKind?: 'FIXED' | 'PERCENT';
    readonly discountValue?: number;
    readonly expiresAt?: string;
    readonly id?: string;
    readonly issuer?: 'PLATFORM' | 'SHOP';
    readonly maxDiscount?: number;
    readonly minSpend?: number;
    readonly minTier?: 'BRONZE' | 'SILVER' | 'GOLD';
    readonly perCustomerLimit?: number;
    readonly scope?: 'ALL' | 'SHOP' | 'MALL';
    readonly shopId?: string;
    readonly startsAt?: string;
    readonly type?: 'PRODUCT' | 'SHIPPING';
  };
  readonly 'CouponController.ManagedCouponResponse': {
    readonly active?: boolean;
    readonly coupon?: OrderService['CouponController.CouponResponse'];
    readonly usageLimit?: number;
    readonly usedCount?: number;
  };
  readonly 'CouponController.MemberQuotaResponse': {
    readonly monthlyQuota?: number;
    readonly periodEnd?: string;
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
    readonly used?: number;
  };
  readonly 'CouponController.PlatformCouponRequest': {
    readonly minTier?: 'BRONZE' | 'SILVER' | 'GOLD';
    readonly scope: 'ALL' | 'SHOP' | 'MALL';
    readonly terms: OrderService['CouponController.TermsRequest'];
  };
  readonly 'CouponController.TermsRequest': {
    readonly code: string;
    readonly discountKind: 'FIXED' | 'PERCENT';
    readonly discountValue: number;
    readonly expiresAt: string;
    readonly maxDiscount?: number;
    readonly minSpend: number;
    readonly perCustomerLimit?: number;
    readonly startsAt?: string;
    readonly type: 'PRODUCT' | 'SHIPPING';
    readonly usageLimit: number;
  };
  readonly 'InternalOrderController.CountResponse': { readonly count?: number };
  readonly 'OrderController.CancelRequest': {
    readonly refundToWallet?: boolean;
    readonly simulatedRefundOutcome?: 'SUCCESS' | 'FAILURE' | 'TIMEOUT';
  };
  readonly 'OrderController.ExchangeRequest': {
    readonly reason: string;
    readonly replacementVariantId: string;
    readonly variantId: string;
  };
  readonly 'OrderController.ReturnOrderRequest': {
    readonly items?: readonly OrderService['UnitsRequest'][];
    readonly reason: string;
    readonly refundToWallet?: boolean;
    readonly simulatedRefundOutcome?: 'SUCCESS' | 'FAILURE' | 'TIMEOUT';
  };
  readonly 'OrderController.ReturnShipmentRequest': {
    readonly carrier:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly trackingNumber: string;
  };
  readonly OrderDetailResponse: {
    readonly gift?: OrderService['Gift'];
    readonly order?: OrderService['OrderResponse'];
    readonly shipTo?: OrderService['ShippingAddress'];
  };
  readonly 'OrderPageResponse OrderDetailResponse': {
    readonly items?: readonly OrderService['OrderDetailResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'OrderPageResponse OrderResponse': {
    readonly items?: readonly OrderService['OrderResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'OrderPageResponse SellerOrderController.SellerOrderResponse': {
    readonly items?: readonly OrderService['SellerOrderController.SellerOrderResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly OrderResponse: {
    readonly cancelReason?:
      | 'OUT_OF_STOCK'
      | 'STOCK_TIMEOUT'
      | 'PAYMENT_FAILED'
      | 'PAYMENT_EXPIRED'
      | 'CUSTOMER_CANCELLED'
      | 'NOT_SHIPPED'
      | 'NOT_ACCEPTED'
      | 'SELLER_BLOCKED';
    readonly cash?: OrderService['Cash'];
    readonly checkoutId?: string;
    readonly createdAt?: string;
    readonly delivery?: OrderService['Delivery'];
    readonly exchange?: OrderService['Exchange'];
    readonly id?: string;
    readonly items?: readonly OrderService['OrderItem'][];
    readonly pointsDiscount?: number;
    readonly productDiscount?: number;
    readonly refundStatus?: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED';
    readonly returnRequest?: OrderService['OrderResponse.ReturnResponse'];
    readonly shipment?: OrderService['Shipment'];
    readonly shippingDiscount?: number;
    readonly shippingFee?: number;
    readonly shopId?: string;
    readonly shopName?: string;
    readonly status?:
      | 'PENDING_STOCK'
      | 'PENDING_PAYMENT'
      | 'PAID'
      | 'SHIPPED'
      | 'EXCHANGE_REQUESTED'
      | 'EXCHANGE_ACCEPTED'
      | 'RETURN_REQUESTED'
      | 'RETURN_DISPUTED'
      | 'RETURNED'
      | 'COMPLETED'
      | 'CANCELLED';
    readonly subtotal?: number;
    readonly total?: number;
  };
  readonly 'OrderResponse.ReturnResponse': {
    readonly decision?: string;
    readonly items?: readonly OrderService['ReturnItem'][];
    readonly pointsBack?: number;
    readonly reason?: string;
    readonly refundAmount?: number;
    readonly refusal?: string;
    readonly requestedAt?: string;
    readonly restockedAt?: string;
    readonly shipment?: OrderService['Shipment'];
  };
  readonly 'SellerOrderController.RefuseReturnRequest': { readonly reason: string };
  readonly 'SellerOrderController.ReplacementRequest': {
    readonly restock?: boolean;
    readonly shipment: OrderService['SellerOrderController.ShipmentRequest'];
  };
  readonly 'SellerOrderController.RestockRequest': {
    readonly items: readonly OrderService['UnitsRequest'][];
  };
  readonly 'SellerOrderController.SellerOrderResponse': {
    readonly deadline?: string;
    readonly gift?: OrderService['Gift'];
    readonly order?: OrderService['OrderResponse'];
    readonly shipTo?: OrderService['ShippingAddress'];
  };
  readonly 'SellerOrderController.ShipmentRequest': {
    readonly carrier:
      'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';
    readonly trackingNumber?: string;
  };
  readonly 'SellerTaxInvoiceController.IssuedInvoice': {
    readonly issuedAt?: string;
    readonly name?: string;
    readonly net?: number;
    readonly number?: string;
    readonly orderId?: string;
    readonly taxId?: string;
    readonly total?: number;
    readonly vat?: number;
  };
  readonly 'TaxInvoiceController.TaxInvoiceRequest': {
    readonly address: string;
    readonly name: string;
    readonly taxId?: string;
  };
  readonly 'TaxInvoiceController.TaxInvoiceResponse': {
    readonly address?: string;
    readonly issuedAt?: string;
    readonly name?: string;
    readonly net?: number;
    readonly number?: string;
    readonly taxId?: string;
    readonly total?: number;
    readonly vat?: number;
  };
  readonly UnitsRequest: { readonly quantity: number; readonly variantId: string };
  readonly 'DeadLetterInbox.DeadLetter': {
    readonly error?: string;
    readonly failedAt?: string;
    readonly id?: string;
    readonly messageKey?: string;
    readonly topic?: string;
  };
  readonly 'JdbcAdminActionLog.Entry': {
    readonly action?: string;
    readonly adminName?: string;
    readonly at?: string;
    readonly id?: string;
    readonly reason?: string;
    readonly targetId?: string;
    readonly targetName?: string;
  };
  readonly 'AdminActionController.EntryPage': {
    readonly items?: readonly OrderService['JdbcAdminActionLog.Entry'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
}

export interface UserService {
  readonly UserProfileDto: {
    readonly blocked?: boolean;
    readonly createdAt?: string;
    readonly displayName?: string;
    readonly email?: string;
    readonly id?: string;
    readonly keycloakSub?: string;
    readonly roles?: readonly string[];
    readonly username?: string;
  };
  readonly 'DeadLetterInbox.DeadLetter': {
    readonly error?: string;
    readonly failedAt?: string;
    readonly id?: string;
    readonly messageKey?: string;
    readonly topic?: string;
  };
  readonly 'JdbcAdminActionLog.Entry': {
    readonly action?: string;
    readonly adminName?: string;
    readonly at?: string;
    readonly id?: string;
    readonly reason?: string;
    readonly targetId?: string;
    readonly targetName?: string;
  };
  readonly 'AdminActionController.EntryPage': {
    readonly items?: readonly UserService['JdbcAdminActionLog.Entry'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'IdentityProvider.Authenticator': {
    readonly addedAt?: string;
    readonly id?: string;
    readonly label?: string;
    readonly passkey?: boolean;
  };
  readonly 'PlatformCounts.Counts': {
    readonly newUsers?: number;
    readonly sellerApplications?: number;
    readonly users?: number;
  };
  readonly 'RenewSubscriptionUseCase.NextCharge': {
    readonly active?: boolean;
    readonly amount?: number;
    readonly chargesAt?: string;
    readonly failed?: boolean;
    readonly period?: 'MONTHLY' | 'ANNUAL';
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly 'Subscription.Offer': {
    readonly amount?: number;
    readonly endsAt?: string;
    readonly fullPrice?: number;
    readonly kind?: 'START' | 'UPGRADE' | 'NEXT_TERM';
    readonly period?: 'MONTHLY' | 'ANNUAL';
    readonly startsAt?: string;
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly SubscriptionPlan: {
    readonly annualPrice?: number;
    readonly monthlyCouponQuota?: number;
    readonly monthlyPrice?: number;
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly 'AccountController.DeletionRequest': {
    readonly giveUpBalance?: boolean;
    readonly username: string;
  };
  readonly 'AddressController.AddressRequest': {
    readonly address: string;
    readonly phone: string;
    readonly postalCode: string;
    readonly recipientName: string;
  };
  readonly 'AddressController.AddressResponse': {
    readonly address?: string;
    readonly id?: string;
    readonly isDefault?: boolean;
    readonly phone?: string;
    readonly postalCode?: string;
    readonly recipientName?: string;
  };
  readonly 'MessageSettingsController.MessageSettingsDto': {
    readonly language: 'th' | 'en';
    readonly orderEmails: boolean;
  };
  readonly 'NotificationController.NotificationPageResponse': {
    readonly items?: readonly UserService['NotificationController.NotificationResponse'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'NotificationController.NotificationResponse': {
    readonly createdAt?: string;
    readonly id?: string;
    readonly kind?:
      | 'ORDER_SHIPPED'
      | 'ORDER_DELIVERED'
      | 'ORDER_NOT_SHIPPED'
      | 'ORDER_NOT_ACCEPTED'
      | 'ORDER_SELLER_BLOCKED'
      | 'ORDER_AUTO_COMPLETED'
      | 'ORDER_REFUNDED'
      | 'ORDER_RETURN_REFUSED'
      | 'ORDER_RETURN_ACCEPTED'
      | 'ORDER_RETURN_REJECTED'
      | 'ORDER_EXCHANGE_ACCEPTED'
      | 'ORDER_EXCHANGE_SHIPPED'
      | 'ORDER_EXCHANGE_REFUSED'
      | 'ORDER_EXCHANGE_SOLD_OUT'
      | 'ORDER_EXCHANGE_EXPIRED'
      | 'SALE_NEW'
      | 'SALE_CANCELLED'
      | 'SALE_NOT_SHIPPED'
      | 'SALE_COMPLETED'
      | 'SALE_RETURN_REQUESTED'
      | 'SALE_RETURNED'
      | 'SALE_RETURN_DELIVERED'
      | 'SALE_EXCHANGE_REQUESTED'
      | 'SALE_EXCHANGE_EXPIRED'
      | 'SHOP_APPROVED'
      | 'SHOP_REJECTED'
      | 'COUPON_EXPIRES'
      | 'STAFF_INVITED'
      | 'PRODUCT_REVIEWED'
      | 'REVIEW_REPLIED'
      | 'REVIEW_REMINDER'
      | 'PRODUCT_LOW_STOCK'
      | 'PRODUCT_QUESTION'
      | 'QUESTION_ANSWERED'
      | 'WISH_BACK_IN_STOCK'
      | 'WISH_PRICE_DROPPED'
      | 'FOLLOWED_NEW_PRODUCT'
      | 'FOLLOWED_SALE_STARTED'
      | 'ADMIN_RETURN_DISPUTED'
      | 'CHAT_FROM_SHOP'
      | 'CHAT_FROM_CUSTOMER'
      | 'MEMBERSHIP_RENEWS_SOON'
      | 'MEMBERSHIP_RENEWED'
      | 'MEMBERSHIP_NOT_PAID'
      | 'MEMBERSHIP_ENDED';
    readonly orderId?: string;
    readonly otherProducts?: number;
    readonly price?: number;
    readonly productName?: string;
    readonly productSlug?: string;
    readonly read?: boolean;
    readonly shopName?: string;
  };
  readonly 'NotificationController.ReadRequest': { readonly until: string };
  readonly 'NotificationController.UnreadCount': { readonly unread?: number };
  readonly 'PushSubscriptionController.PushSettings': {
    readonly endpoints?: readonly string[];
    readonly publicKey?: string;
  };
  readonly 'PushSubscriptionController.SubscribeRequest': {
    readonly endpoint: string;
    readonly keys: UserService['PushSubscriptionController.SubscribeRequest.Keys'];
    readonly language: 'th' | 'en';
  };
  readonly 'PushSubscriptionController.SubscribeRequest.Keys': {
    readonly auth: string;
    readonly p256dh: string;
  };
  readonly 'SellerApplicationController.AdminSellerApplicationResponse': {
    readonly application?: UserService['SellerApplicationController.SellerApplicationResponse'];
    readonly email?: string;
    readonly userId?: string;
    readonly username?: string;
  };
  readonly 'SellerApplicationController.RejectSellerApplicationRequest': {
    readonly reason: string;
  };
  readonly 'SellerApplicationController.SellerApplicationResponse': {
    readonly createdAt?: string;
    readonly description?: string;
    readonly id?: string;
    readonly phone?: string;
    readonly pickupAddress?: string;
    readonly rejectionReason?: string;
    readonly reviewedAt?: string;
    readonly shopName?: string;
    readonly status?: 'PENDING' | 'APPROVED' | 'REJECTED';
  };
  readonly 'SellerApplicationController.SubmitSellerApplicationRequest': {
    readonly description: string;
    readonly phone: string;
    readonly pickupAddress: string;
    readonly shopName: string;
  };
  readonly 'ShopStaffController.InviteRequest': {
    readonly permissions: readonly ('PRODUCTS' | 'ORDERS' | 'CHAT' | 'COUPONS' | 'REPORTS')[];
    readonly username: string;
  };
  readonly 'ShopStaffController.MembershipResponse': {
    readonly accepted?: boolean;
    readonly id?: string;
    readonly ownerName?: string;
    readonly permissions?: readonly ('PRODUCTS' | 'ORDERS' | 'CHAT' | 'COUPONS' | 'REPORTS')[];
    readonly shopName?: string;
  };
  readonly 'ShopStaffController.PermissionsRequest': {
    readonly permissions: readonly ('PRODUCTS' | 'ORDERS' | 'CHAT' | 'COUPONS' | 'REPORTS')[];
  };
  readonly 'ShopStaffController.StaffResponse': {
    readonly accepted?: boolean;
    readonly displayName?: string;
    readonly id?: string;
    readonly permissions?: readonly ('PRODUCTS' | 'ORDERS' | 'CHAT' | 'COUPONS' | 'REPORTS')[];
    readonly username?: string;
  };
  readonly 'SubscriptionController.MembershipResponse': {
    readonly monthlyQuota?: number;
    readonly periodEnd?: string;
    readonly periodStart?: string;
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly 'SubscriptionController.OverviewResponse': {
    readonly current?: UserService['SubscriptionController.TermResponse'];
    readonly next?: UserService['SubscriptionController.TermResponse'];
    readonly offers?: readonly UserService['Subscription.Offer'][];
    readonly pendingPurchase?: UserService['SubscriptionController.PurchaseResponse'];
    readonly plans?: readonly UserService['SubscriptionPlan'][];
    readonly renewal?: UserService['RenewSubscriptionUseCase.NextCharge'];
  };
  readonly 'SubscriptionController.PurchaseRequest': {
    readonly period: 'MONTHLY' | 'ANNUAL';
    readonly tier: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly 'SubscriptionController.PurchaseResponse': {
    readonly amount?: number;
    readonly expiresAt?: string;
    readonly id?: string;
    readonly kind?: 'START' | 'UPGRADE' | 'NEXT_TERM';
    readonly period?: 'MONTHLY' | 'ANNUAL';
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly 'SubscriptionController.RenewalRequest': { readonly active: boolean };
  readonly 'SubscriptionController.TermResponse': {
    readonly endsAt?: string;
    readonly period?: 'MONTHLY' | 'ANNUAL';
    readonly startsAt?: string;
    readonly tier?: 'BRONZE' | 'SILVER' | 'GOLD';
  };
  readonly 'UserController.BlockRequest': { readonly blocked: boolean; readonly reason?: string };
  readonly 'UserController.UserPageResponse': {
    readonly items?: readonly UserService['UserProfileDto'][];
    readonly page?: number;
    readonly size?: number;
    readonly totalItems?: number;
    readonly totalPages?: number;
  };
  readonly 'org.springframework.web.servlet.mvc.method.annotation.SseEmitter': {
    readonly timeout?: number;
  };
}
