import * as m from './api.models';
import {
  CatalogService,
  InventoryService,
  MockPaymentService,
  OrderService,
  UserService,
} from './api.schema';

/*
 * Compares the types of the website with what the services say about their API. Nothing of it reaches the browser: when
 * a service changes, the build of the website stops here, and the error names the field.
 *
 * The services cannot say which of their fields may be null, so that is only written down in api.models.ts. They also
 * only know the action of an AdminAction as a text.
 */

type Known<T> = Exclude<T, null | undefined>;
type Same<A, B> = [A] extends [B] ? ([B] extends [A] ? true : false) : false;

/** The fields that differ, such as "items.status". Never when there are none. */
export type Differences<Website, Service, Path extends string = ''> = [Known<Website>] extends [
  readonly (infer A)[],
]
  ? [Known<Service>] extends [readonly (infer B)[]]
    ? Differences<A, B, Path>
    : Path
  : [Known<Website>] extends [object]
    ? [Known<Service>] extends [object]
      ? {
          [K in keyof Known<Website> & string]: K extends keyof Known<Service>
            ? Differences<Known<Website>[K], Known<Service>[K], `${Path}.${K}`>
            : `${Path}.${K} is unknown to the service`;
        }[keyof Known<Website> & string]
      : Path
    : Same<Known<Website>, Known<Service>> extends true
      ? never
      : Path;

type Required<T> = {
  [K in keyof T & string]-?: undefined extends T[K] ? never : K;
}[keyof T & string];

/** What the service insists on, and the website does not send. */
type Missing<Website, Service> = Exclude<Required<Service>, keyof Website>;

type Answers<_ extends never> = true;
type Requests<_ extends never> = true;

export type CheckedAnswers = [
  Answers<
    Differences<m.Page<m.Conversation>, CatalogService['ChatController.ConversationPageResponse']>
  >,
  Answers<
    Differences<m.Page<m.ChatReport>, CatalogService['ChatReportController.ReportPageResponse']>
  >,
  Answers<
    Differences<
      m.Page<m.ContentReport>,
      CatalogService['ContentReportController.ReportPageResponse']
    >
  >,
  Answers<Differences<m.Page<m.Order>, OrderService['OrderPageResponse OrderResponse']>>,
  Answers<
    Differences<
      m.Page<m.SellerOrder>,
      OrderService['OrderPageResponse SellerOrderController.SellerOrderResponse']
    >
  >,
  Answers<
    Differences<m.Page<m.OrderDetail>, OrderService['OrderPageResponse OrderDetailResponse']>
  >,
  Answers<Differences<m.SearchSuggestions, CatalogService['CatalogResponses.SuggestionsResponse']>>,
  Answers<Differences<m.Category, CatalogService['CatalogResponses.CategoryResponse']>>,
  Answers<Differences<m.Shop, CatalogService['CatalogResponses.ShopResponse']>>,
  Answers<Differences<m.FollowedShop, CatalogService['ShopFollowerRepository.FollowedShop']>>,
  Answers<
    Differences<
      m.MallApplication,
      CatalogService['MallApplicationController.MallApplicationResponse']
    >
  >,
  Answers<
    Differences<
      m.AdminMallApplication,
      CatalogService['MallApplicationController.AdminMallApplicationResponse']
    >
  >,
  Answers<Differences<m.ProductCard, CatalogService['CatalogResponses.ProductCardResponse']>>,
  Answers<Differences<m.Review, CatalogService['ReviewController.ReviewResponse']>>,
  Answers<Differences<m.ReviewPage, CatalogService['ReviewController.ReviewPageResponse']>>,
  Answers<Differences<m.ShopReview, CatalogService['SellerReviewController.ShopReviewResponse']>>,
  Answers<Differences<m.Question, CatalogService['QuestionController.QuestionResponse']>>,
  Answers<Differences<m.ShopQuestion, CatalogService['QuestionController.ShopQuestionResponse']>>,
  Answers<Differences<m.OwnReview, CatalogService['ReviewController.OwnReviewResponse']>>,
  Answers<Differences<m.ProductImport, CatalogService['ProductCsvController.ImportResponse']>>,
  Answers<Differences<m.ManagedProduct, CatalogService['CatalogResponses.ManagedProductResponse']>>,
  Answers<Differences<m.ProductDetail, CatalogService['CatalogResponses.ProductDetailResponse']>>,
  Answers<
    Differences<m.PricedProduct, CatalogService['ProductPriceController.PricedProductResponse']>
  >,
  Answers<
    Differences<m.PriceChangeResult, CatalogService['ProductPriceController.PriceChangeResponse']>
  >,
  Answers<Differences<m.ShopFront, CatalogService['ShopFrontController.ShopFrontResponse']>>,
  Answers<
    Differences<m.EditedShopFront, CatalogService['ShopFrontController.EditedFrontResponse']>
  >,
  Answers<Differences<m.Banner, CatalogService['BannerController.BannerResponse']>>,
  Answers<Differences<m.ManagedBanner, CatalogService['BannerController.ManagedBannerResponse']>>,
  Answers<Differences<m.SynonymGroup, CatalogService['SynonymGroup']>>,
  Answers<Differences<m.MissedSearch, CatalogService['SearchTerms.Missed']>>,
  Answers<Differences<m.AutoReply, CatalogService['AutoReplyController.AutoReplySetting']>>,
  Answers<Differences<m.ResponseTime, CatalogService['AutoReplyRepository.ResponseTime']>>,
  Answers<Differences<m.QuickReplies, CatalogService['ShopFrontController.QuickReplies']>>,
  Answers<Differences<m.CatalogCounts, CatalogService['PlatformCounts.Counts']>>,
  Answers<Differences<m.SellerProduct, CatalogService['CatalogResponses.SellerProductResponse']>>,
  Answers<
    Differences<
      m.ManagedCategory,
      CatalogService['AdminCategoryController.ManagedCategoryResponse']
    >
  >,
  Answers<Differences<Omit<m.AdminAction, 'action'>, CatalogService['JdbcAdminActionLog.Entry']>>,
  Answers<Differences<m.DeadLetter, CatalogService['DeadLetterInbox.DeadLetter']>>,
  Answers<Differences<m.Conversation, CatalogService['ChatController.ConversationResponse']>>,
  Answers<Differences<m.ChatMessage, CatalogService['ChatMessage']>>,
  Answers<Differences<m.ChatThread, CatalogService['ChatController.ThreadResponse']>>,
  Answers<Differences<m.ProductViews, CatalogService['CountProductViewsUseCase.Summary']>>,
  Answers<
    Differences<m.VariantName, CatalogService['SellerCatalogController.VariantNameResponse']>
  >,
  Answers<
    Differences<m.ProductStockTotal, InventoryService['InventoryController.ProductTotalResponse']>
  >,
  Answers<
    Differences<m.VariantAvailability, InventoryService['InventoryController.AvailabilityResponse']>
  >,
  Answers<Differences<m.StockItem, InventoryService['InventoryController.StockResponse']>>,
  Answers<
    Differences<m.StockChangeResult, InventoryService['InventoryController.StockChangeResponse']>
  >,
  Answers<Differences<m.StockMovement, InventoryService['StockMovement']>>,
  Answers<Differences<m.BookDifference, InventoryService['JdbcBookDifferences.StoredDifference']>>,
  Answers<Differences<m.DeadLetter, InventoryService['DeadLetterInbox.DeadLetter']>>,
  Answers<Differences<m.Cart, OrderService['CartController.CartResponse']>>,
  Answers<Differences<m.MemberQuota, OrderService['CouponController.MemberQuotaResponse']>>,
  Answers<Differences<m.Coupon, OrderService['CouponController.CouponResponse']>>,
  Answers<Differences<m.CollectedCoupon, OrderService['CouponController.CollectedCouponResponse']>>,
  Answers<Differences<m.UsableCoupon, OrderService['CheckoutController.UsableCoupon']>>,
  Answers<Differences<m.ManagedCoupon, OrderService['CouponController.ManagedCouponResponse']>>,
  Answers<Differences<m.ManagedBundle, OrderService['BundleController.ManagedBundleResponse']>>,
  Answers<Differences<m.CheckoutPreview, OrderService['CheckoutController.PreviewResponse']>>,
  Answers<Differences<m.Checkout, OrderService['CheckoutController.CheckoutResponse']>>,
  Answers<Differences<m.OrderDetail, OrderService['OrderDetailResponse']>>,
  Answers<Differences<m.SellerOrder, OrderService['SellerOrderController.SellerOrderResponse']>>,
  Answers<Differences<m.PointsAccount, OrderService['LoyaltyPoints.Account']>>,
  Answers<Differences<m.TaxInvoice, OrderService['TaxInvoiceController.TaxInvoiceResponse']>>,
  Answers<Differences<m.IssuedInvoice, OrderService['SellerTaxInvoiceController.IssuedInvoice']>>,
  Answers<Differences<m.SalesSummary, OrderService['SellerSalesUseCase.Summary']>>,
  Answers<Differences<m.PlatformSales, OrderService['PlatformOverviewUseCase.Overview']>>,
  Answers<Differences<m.ShopInterest, OrderService['SellerSalesUseCase.Interest']>>,
  Answers<Differences<m.OrderReportRow, OrderService['SalesReport.OrderRow']>>,
  Answers<Differences<m.PendingEarnings, OrderService['SellerEarnings.Earnings']>>,
  Answers<Differences<Omit<m.AdminAction, 'action'>, OrderService['JdbcAdminActionLog.Entry']>>,
  Answers<Differences<m.DeadLetter, OrderService['DeadLetterInbox.DeadLetter']>>,
  Answers<Differences<m.Payment, MockPaymentService['PaymentController.PaymentResponse']>>,
  Answers<Differences<m.Wallet, MockPaymentService['WalletController.BalanceResponse']>>,
  Answers<Differences<m.WalletEntry, MockPaymentService['WalletEntry']>>,
  Answers<
    Differences<m.BookDifference, MockPaymentService['JdbcBookDifferences.StoredDifference']>
  >,
  Answers<Differences<m.DeadLetter, MockPaymentService['DeadLetterInbox.DeadLetter']>>,
  Answers<
    Differences<
      m.SellerApplication,
      UserService['SellerApplicationController.SellerApplicationResponse']
    >
  >,
  Answers<
    Differences<
      m.AdminSellerApplication,
      UserService['SellerApplicationController.AdminSellerApplicationResponse']
    >
  >,
  Answers<Differences<m.UserProfile, UserService['UserProfileDto']>>,
  Answers<Differences<m.UserCounts, UserService['PlatformCounts.Counts']>>,
  Answers<Differences<m.Authenticator, UserService['IdentityProvider.Authenticator']>>,
  Answers<
    Differences<m.SubscriptionOverview, UserService['SubscriptionController.OverviewResponse']>
  >,
  Answers<
    Differences<m.SubscriptionPurchase, UserService['SubscriptionController.PurchaseResponse']>
  >,
  Answers<Differences<m.SavedAddress, UserService['AddressController.AddressResponse']>>,
  Answers<Differences<m.PushSettings, UserService['PushSubscriptionController.PushSettings']>>,
  Answers<
    Differences<m.MessageSettings, UserService['MessageSettingsController.MessageSettingsDto']>
  >,
  Answers<
    Differences<m.AppNotification, UserService['NotificationController.NotificationResponse']>
  >,
  Answers<Differences<m.ShopStaff, UserService['ShopStaffController.StaffResponse']>>,
  Answers<Differences<Omit<m.AdminAction, 'action'>, UserService['JdbcAdminActionLog.Entry']>>,
  Answers<Differences<m.DeadLetter, UserService['DeadLetterInbox.DeadLetter']>>,
];

export type CheckedRequests = [
  Requests<
    | Differences<m.Sale, CatalogService['SellerCatalogController.SaleRequest']>
    | Missing<m.Sale, CatalogService['SellerCatalogController.SaleRequest']>
  >,
  Requests<
    | Differences<m.ProductRequest, CatalogService['SellerCatalogController.ProductRequest']>
    | Missing<m.ProductRequest, CatalogService['SellerCatalogController.ProductRequest']>
  >,
  Requests<
    | Differences<m.PriceChange, CatalogService['ProductPriceController.PriceChangeRequest']>
    | Missing<m.PriceChange, CatalogService['ProductPriceController.PriceChangeRequest']>
  >,
  Requests<
    | Differences<m.ShopFrontRequest, CatalogService['ShopFrontController.ArrangeRequest']>
    | Missing<m.ShopFrontRequest, CatalogService['ShopFrontController.ArrangeRequest']>
  >,
  Requests<
    | Differences<m.AutoReply, CatalogService['AutoReplyController.AutoReplySetting']>
    | Missing<m.AutoReply, CatalogService['AutoReplyController.AutoReplySetting']>
    | Differences<m.QuickReplies, CatalogService['ShopFrontController.QuickReplies']>
    | Missing<m.QuickReplies, CatalogService['ShopFrontController.QuickReplies']>
  >,
  Requests<
    | Differences<m.StockChange, InventoryService['InventoryController.StockChangeRequest']>
    | Missing<m.StockChange, InventoryService['InventoryController.StockChangeRequest']>
  >,
  Requests<
    | Differences<m.ShippingOption, CatalogService['SellerCatalogController.ShippingOptionRequest']>
    | Missing<m.ShippingOption, CatalogService['SellerCatalogController.ShippingOptionRequest']>
  >,
  Requests<
    | Differences<m.CouponRequest, OrderService['CouponController.TermsRequest']>
    | Missing<m.CouponRequest, OrderService['CouponController.TermsRequest']>
  >,
  Requests<
    | Differences<m.BundleRequest, OrderService['BundleController.BundleRequest']>
    | Missing<m.BundleRequest, OrderService['BundleController.BundleRequest']>
  >,
  Requests<
    | Differences<m.PreviewRequest, OrderService['CheckoutController.PreviewRequest']>
    | Missing<m.PreviewRequest, OrderService['CheckoutController.PreviewRequest']>
  >,
  Requests<
    | Differences<m.CheckoutRequest, OrderService['CheckoutController.CheckoutRequest']>
    | Missing<m.CheckoutRequest, OrderService['CheckoutController.CheckoutRequest']>
  >,
  Requests<
    | Differences<m.Units, OrderService['UnitsRequest']>
    | Missing<m.Units, OrderService['UnitsRequest']>
  >,
  Requests<
    | Differences<m.Units, OrderService['CartController.AddItemRequest']>
    | Missing<m.Units, OrderService['CartController.AddItemRequest']>
  >,
  Requests<
    | Differences<m.TaxInvoiceRequest, OrderService['TaxInvoiceController.TaxInvoiceRequest']>
    | Missing<m.TaxInvoiceRequest, OrderService['TaxInvoiceController.TaxInvoiceRequest']>
  >,
  Requests<
    | Differences<m.NewShipment, OrderService['SellerOrderController.ShipmentRequest']>
    | Missing<m.NewShipment, OrderService['SellerOrderController.ShipmentRequest']>
  >,
  Requests<
    | Differences<
        m.SellerApplicationRequest,
        UserService['SellerApplicationController.SubmitSellerApplicationRequest']
      >
    | Missing<
        m.SellerApplicationRequest,
        UserService['SellerApplicationController.SubmitSellerApplicationRequest']
      >
  >,
  Requests<
    | Differences<m.AddressRequest, UserService['AddressController.AddressRequest']>
    | Missing<m.AddressRequest, UserService['AddressController.AddressRequest']>
  >,
  Requests<
    | Differences<m.MessageSettings, UserService['MessageSettingsController.MessageSettingsDto']>
    | Missing<m.MessageSettings, UserService['MessageSettingsController.MessageSettingsDto']>
  >,
];
