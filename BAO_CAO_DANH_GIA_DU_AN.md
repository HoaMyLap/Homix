# 📋 BÁO CÁO KIỂM TOÁN & ĐÁNH GIÁ KỸ THUẬT TOÀN DIỆN DỰ ÁN HOMIX v2.0 (SMART PROJECT MANAGER)

- **Ngày thực hiện kiểm toán:** 26/10/2026
- **Phạm vi rà soát:** 100% mã nguồn và tài liệu dự án (`e:\Embe\KL`), bao gồm:
  - **Hạ tầng & CSDL:** `docker-compose.yml`, `.github/workflows/ci-cd.yml`, `init-db/schema.sql` (21 bảng thực thể + 1 bảng tập hợp + 19 indexes).
  - **Backend (`server/`):** `build.gradle`, `application.yml`, **88 tệp mã nguồn Java** trong `src/main/java/com/example/smartmanager/**` và **11 tệp kiểm thử JUnit 5** trong `src/test/java/com/example/smartmanager/**`.
  - **Frontend (`client/`):** `package.json`, `next.config.ts`, **35 tệp TypeScript/React** trong `src/app/**`, `src/components/**`, `src/hooks/**`, `src/lib/**`.
  - **Tài liệu Thiết kế & Khóa luận (`docs/`):** `functional_spec.md`, `project_roadmap.md`, `KE_HOACH_HOAN_THIEN_HOMIX_V2.md`, `TASKS.md`, `Suon_Bao_Cao.md`, `PROJECT_THESIS_KNOWLEDGE_BASE.md`.

---

## MỤC LỤC

1. [Tổng quan Kiến trúc & Đánh giá Mức độ Hoàn thiện](#1-tổng-quan-kiến-trúc--đánh-giá-mức-độ-hoàn-thiện)
2. [PHẦN I: Dự án đã làm được những gì? (Chi tiết theo từng phân hệ)](#2-phần-i-dự-án-đã-làm-được-những-gì-chi-tiết-theo-từng-phân-hệ)
   - [2.1. Hạ tầng Backend, Xác thực & Bảo mật phiên](#21-hạ-tầng-backend-xác-thực--bảo-mật-phiên)
   - [2.2. Hệ thống Phân quyền Đa tầng RBAC + ABAC (16 Quyền hạn)](#22-hệ-thống-phân-quyền-đa-tầng-rbac--abac-16-quyền-hạn)
   - [2.3. Quản lý Workspace, Dự án, Hạn ngạch (Quota) & Phê duyệt 2 bước](#23-quản-lý-workspace-dự-án-hạn-ngạch-quota--phê-duyệt-2-bước)
   - [2.4. Bảng Kanban Thời gian thực, List View, Fractional Positioning & Schedulers](#24-bảng-kanban-thời-gian-thực-list-view-fractional-positioning--schedulers)
   - [2.5. Động cơ Trợ lý AI (NVIDIA Nemotron 3 Ultra) & Hàng đợi Redis Queue](#25-động-cơ-trợ-lý-ai-nvidia-nemotron-3-ultra--hàng-đợi-redis-queue)
   - [2.6. Thảo luận Đa tầng, Redis Presence Detection, Phòng Chat & Kho Tài liệu MinIO](#26-thảo-luận-đa-tầng-redis-presence-detection-phòng-chat--kho-tài-liệu-minio)
   - [2.7. Cổng Thanh toán Đa kênh, Admin Portal, Đa ngôn ngữ & CI/CD](#27-cổng-thanh-toán-đa-kênh-admin-portal-đa-ngôn-ngữ--cicd)
3. [PHẦN II: Dự án còn thiếu những gì? (Các tính năng giả lập, bỏ dở hoặc chưa đồng bộ)](#3-phần-ii-dự-án-còn-thiếu-những-gì-các-tính-năng-giả-lập-bỏ-dở-hoặc-chưa-đồng-bộ)
4. [PHẦN III: Các điểm cần cải thiện (Lỗ hổng bảo mật, Lỗi logic, Hiệu năng & Chất lượng mã)](#4-phần-iii-các-điểm-cần-cải-thiện-lỗ-hổng-bảo-mật-lỗi-logic-hiệu-năng--chất-lượng-mã)
   - [4.1. Các lỗ hổng bảo mật cần vá ngay (Critical / High)](#41-các-lỗ-hổng-bảo-mật-cần-vá-ngay-critical--high)
   - [4.2. Các lỗi logic nghiệp vụ ở Backend & Frontend (Medium)](#42-các-lỗi-logic-nghiệp-vụ-ở-backend--frontend-medium)
   - [4.3. Sai khác giữa `init-db/schema.sql` và JPA Entities](#43-sai-khác-giữa-init-dbschemasql-và-jpa-entities)
   - [4.4. Tối ưu hiệu năng, Truy vấn N+1 & Ranh giới Transaction](#44-tối-ưu-hiệu-năng-truy-vấn-n1--ranh-giới-transaction)
   - [4.5. Cải thiện Kiến trúc Frontend, UI/UX, Đa ngôn ngữ & Accessibility](#45-cải-thiện-kiến-trúc-frontend-uiux-đa-ngôn-ngữ--accessibility)
   - [4.6. Đánh giá & Cải thiện Bộ Kiểm thử Tự động (`src/test`)](#46-đánh-giá--cải-thiện-bộ-kiểm-thử-tự-động-srctest)
5. [Bảng Tổng hợp Ưu tiên Hành động (Actionable Roadmap)](#5-bảng-tổng-hợp-ưu-tiên-hành-động-actionable-roadmap)

---

## 1. TỔNG QUAN KIẾN TRÚC & ĐÁNH GIÁ MỨC ĐỘ HOÀN THIỆN

**Homix v2.0 (SmartProjectManager)** được thiết kế theo mô hình **Modular Monolith phân tầng (N-Tier)** kết hợp xử lý bất đồng bộ qua **Redis Queue** và đồng bộ thời gian thực qua **WebSocket STOMP**.

```mermaid
flowchart TD
    subgraph Client["Tầng Giao Diện - Next.js 16.2 / React 19 / Tailwind CSS v4 (Port 3000)"]
        UI_Pages["12 App Router Pages (Landing, Login, Register, Workspace, Project, Checkout, Profile, Notifications, Admin...)"]
        UI_Kanban["12 Kanban & Project Components (Board, ListView, Card, Column, Header, Drawer, Discussion, AiReport, Files...)"]
        UI_WS["Singleton STOMP Manager (socket.ts + useProjectSocket.ts)"]
        UI_Lib["REST Client (api.ts) + Song ngữ Việt/Anh (i18n.tsx)"]
    end

    subgraph Server["Tầng Ứng Dụng - Spring Boot 3.4.1 / Java 21 LTS (Port 8000 -> 8080)"]
        Sec["Chuỗi Bảo Mật (RateLimitingFilter + JwtAuthenticationFilter + AuthChannelInterceptor)"]
        API["14 REST Controllers + STOMP Broker (/topic/projects, /workspaces, /notifications, /chat)"]
        Biz["Tầng Dịch Vụ (SecurityService 16 quyền, TaskService Fractional, AiService, PaymentService, MinioService)"]
        Bg["Luồng Nền & Lập Lịch (AiWorker, EmailWorker, PositionReindex, DeadlineReminder, SubscriptionExpiration)"]
    end

    subgraph Data["Tầng Dữ Liệu & Hạ Tầng (Docker Compose)"]
        PG[("PostgreSQL 15 (21 Entity Tables + 1 Collection Table)")]
        REDIS[("Redis 7 (JWT Blacklist, Rate Limit, Presence Set, 2 Queues)")]
        MINIO[("MinIO S3 (Public images/* & Private documents/*)")]
    end

    UI_Pages --> UI_Kanban --> UI_Lib & UI_WS
    UI_Lib <-->|HTTP REST + Bearer JWT| Sec
    UI_WS <-->|SockJS STOMP /ws + JWT| Sec
    Sec --> API --> Biz
    Biz --> PG & REDIS & MINIO
    Bg <--> REDIS & PG
```

### Bảng Chấm điểm Mức độ Hoàn thiện Hiện tại:

| Phân hệ / Khía cạnh | Mức độ hoàn thiện | Đánh giá tóm tắt |
| :--- | :---: | :--- |
| **1. Chức năng Nghiệp vụ (Features)** | **90%** | Đầy đủ các phân hệ lớn: Auth, RBAC 16 quyền, Workspace, Project, Kanban/List View, AI Report 5 phần + 6 loại biểu đồ, AI Subtasks, AI Search, Thảo luận cây, Chat nhóm, Kho tài liệu đa tầng, Thanh toán VIP, Admin Portal, Xuất/Nhập Excel. |
| **2. Kiến trúc & Đồng bộ Real-time** | **85%** | Đã tách các component Kanban/Workspace, gom kết nối WebSocket thành 1 Singleton (`StompConnectionManager`), xử lý hàng đợi Redis (`LPUSH`/`BRPOP`) cho AI và Email, áp dụng Fractional Positioning kèm `@Version`. |
| **3. Bảo mật Hệ thống (Security)** | **65%** | Có nền tảng tốt (BCrypt, JWT Blacklist, Rate Limiter, STOMP Interceptor, VNPay HMAC-SHA512), nhưng còn tồn tại **lỗ hổng bypass thanh toán tại `/confirm-payment`**, **lộ `passwordHash` ở API xem like**, và **IDOR khi xóa file/folder/role**. |
| **4. Hiệu năng & Tối ưu CSDL** | **72%** | Schema 22 bảng chuẩn hóa tốt và có 19 indexes, nhưng một số hàm Service vẫn bị truy vấn $N+1$ (đặc biệt là lấy tài liệu tổng hợp và lịch sử chat) và giữ `@Transactional` khi chờ gọi HTTP AI / SMTP. |
| **5. Kiểm thử & Đảm bảo chất lượng** | **60%** | Có 11 file test JUnit 5 + Mockito và workflow GitHub Actions, nhưng thiếu test cho hơn một nửa số Service/Controller và 2 bài `@SpringBootTest` phụ thuộc cứng vào Docker đang chạy. |

---

## 2. PHẦN I: DỰ ÁN ĐÃ LÀM ĐƯỢC NHỮNG GÌ? (CHI TIẾT THEO TỪNG PHÂN HỆ)

### 2.1. Hạ tầng Backend, Xác thực & Bảo mật phiên (`auth/*`, `config/*`)
1. **Cấu hình nền tảng (`build.gradle`, `application.yml`, `SmartManagerApplication.java`)**:
   - Sử dụng **Spring Boot 3.4.1** và **Java 21 LTS**.
   - Bật `@EnableScheduling` và `@EnableAsync`, cố định múi giờ mặc định toàn hệ thống là `Asia/Ho_Chi_Minh`.
   - Cấu hình Multipart cho phép tải tệp lên tới `50MB`.
2. **Đăng ký, Đăng nhập & Khởi tạo System Admin (`AuthController.java`, `AuthService.java`)**:
   - `POST /api/auth/register`: Mã hóa mật khẩu bằng `BCryptPasswordEncoder`. Tự động nhận diện email quản trị (`hoamyngothi@gmail.com` / `hoamyngoithi@gmail.com`) để cấp `systemRole = ADMIN` và gói `ENTERPRISE`.
   - `POST /api/auth/login`: Xác thực thông tin đăng nhập và cấp JWT ký bằng thuật toán `HS256` (thời hạn 24 giờ).
   - Sự kiện `ApplicationReadyEvent` (`initSystemAdmin`): Tự động đảm bảo quyền `ADMIN` + `ENTERPRISE` cho tài khoản quản trị khi khởi động server.
3. **Đăng nhập Google OAuth 2.0 (`POST /api/auth/google`)**:
   - Hỗ trợ xác thực qua cả `id_token` (`oauth2.googleapis.com/tokeninfo`) và `access_token` (`googleapis.com/oauth2/v3/userinfo`). Tự động tạo mới người dùng nếu email chưa tồn tại và cập nhật ảnh đại diện từ Google.
4. **Đăng xuất & Thu hồi Token tức thì (`POST /api/auth/logout`, `TokenBlacklistService.java`)**:
   - Lưu token bị đăng xuất vào Redis với khóa `token:blacklist:<jwt>` và TTL 24 giờ.
   - `JwtAuthenticationFilter` và `AuthChannelInterceptor` kiểm tra blacklist trên mọi request HTTP và mọi phiên kết nối WebSocket.

### 2.2. Hệ thống Phân quyền Đa tầng RBAC + ABAC (`SecurityService.java`, `WorkspaceRoleController.java`)
- Thiết kế ma trận **16 quyền hạn hạt mịn** (`WORKSPACE_VIEW`, `WORKSPACE_UPDATE`, `WORKSPACE_DELETE`, `WORKSPACE_MEMBER_INVITE`, `WORKSPACE_MEMBER_REMOVE`, `WORKSPACE_ROLE_MANAGE`, `PROJECT_VIEW`, `PROJECT_CREATE`, `PROJECT_UPDATE`, `PROJECT_DELETE`, `TASK_VIEW`, `TASK_CREATE`, `TASK_EDIT`, `TASK_DELETE`, `TASK_COMMENT_CREATE`, `TASK_COMMENT_DELETE`).
- Hàm `hasPermission(workspaceId, userId, requiredPermission)` kiểm tra theo thứ tự ưu tiên 5 bước:
  1. **Quyền ghi đè cá nhân (`workspace_member_permissions`)**: Cho phép cấp (`isAllowed = true`) hoặc thu hồi (`isAllowed = false`) từng quyền riêng lẻ trên một thành viên cụ thể.
  2. **Kiểm tra tư cách thành viên Workspace (`workspace_members`)**.
  3. **Admin Bypass**: Nếu vai trò là `ADMIN` -> luôn cho phép.
  4. **Vai trò tùy chỉnh (`workspace_roles` & `workspace_role_permissions`)**: Kiểm tra quyền theo `role_id` được gán.
  5. **Vai trò mặc định (`MEMBER` / `VIEWER`)**: `MEMBER` có đầy đủ quyền tác nghiệp trừ các quyền quản trị Workspace; `VIEWER` chỉ có quyền xem (`*_VIEW`).
- Cung cấp đầy đủ giao diện quản lý Vai trò tùy chỉnh (`Custom Role Manager Modal`) và ghi đè quyền cá nhân (`Inherit / Allow / Deny`) tại `client/src/components/workspace/WorkspaceModals.tsx`.

### 2.3. Quản lý Workspace, Dự án, Hạn ngạch (Quota) & Phê duyệt 2 bước (`workspaces/*`, `projects/*`, `notifications/*`)
1. **Kiểm soát Hạn ngạch Gói dịch vụ (SaaS Quota)**:
   - Người dùng gói `FREE` chỉ được sở hữu tối đa **3 Workspaces** (`WorkspaceService.java:74-89`) và tạo tối đa **5 Dự án trên mỗi Workspace** (`ProjectService.java:29-44`).
   - Người dùng gói `PRO`, `ENTERPRISE` hoặc `System Admin` được mở khóa không giới hạn.
2. **Đồng bộ Thành viên giữa Workspace và Dự án**:
   - Khi tạo dự án mới, hệ thống tự động sao chép danh sách thành viên từ `workspace_members` sang `project_members` và gán người tạo làm `ADMIN` của dự án.
   - Khi thêm/xóa/cập nhật vai trò thành viên ở Workspace, hệ thống tự động đồng bộ xuống toàn bộ các dự án trong Workspace và phát thông điệp WebSocket `/topic/workspaces/{wsId}` cùng `/topic/projects/{projId}`.
   - Phân tách phạm vi hiển thị dự án: Thành viên được mời riêng vào một dự án cụ thể chỉ được gán quyền `VIEWER` ở mức Workspace và chỉ nhìn thấy đúng những dự án mà họ tham gia trong `project_members`.
3. **Quy trình Phê duyệt Xóa Dự án 2 Bước (`ProjectDeletionRequestEntity`)**:
   - Chỉ Workspace Admin mới được xóa trực tiếp dự án.
   - Project Admin (không phải Workspace Admin) phải tạo yêu cầu xóa kèm lý do (`POST /api/projects/{projectId}/deletion-request`), chuyển trạng thái dự án sang `DELETION_PENDING` và gửi thông báo cho các Workspace Admin để **Phê duyệt (`approve`)** hoặc **Từ chối (`reject`)**.
4. **Mời thành viên (Đơn lẻ & Hàng loạt từ Excel) và Xin rời nhóm**:
   - Hỗ trợ mời qua email đơn lẻ hoặc tải file Excel danh sách email (`POST /api/notifications/invite-batch`).
   - Hỗ trợ quy trình thành viên xin rời Dự án / Workspace (`POST /api/notifications/request-leave`) và Admin duyệt/từ chối (`POST /api/notifications/{id}/respond-leave`), có kiểm tra chặn nếu người xin rời là Admin duy nhất của Workspace.

### 2.4. Bảng Kanban Thời gian thực, List View, Fractional Positioning & Schedulers (`tasks/*`, `components/kanban/*`)
1. **Giao diện Quản lý Công việc Đa chế độ**:
   - **Chế độ Bảng Kéo-Thả (`KanbanBoard.tsx`, `KanbanColumn.tsx`, `KanbanCard.tsx`)**: 3 cột trạng thái (`TODO`, `IN_PROGRESS`, `DONE`), hiển thị độ ưu tiên, hạn chót, người thực hiện, thanh tiến độ Subtasks.
   - **Chế độ Danh sách (`KanbanListView.tsx`)**: Hiển thị dạng bảng với bộ lọc nhanh (Từ khóa, Độ ưu tiên, Việc của tôi), sắp xếp đa chiều theo Tiêu đề, Trạng thái, Độ ưu tiên, Hạn chót, Ngày tạo và đổi nhanh trạng thái trực tiếp trên dòng.
   - **Nhập hàng loạt từ Excel (`ExcelImportModal` trong `ProjectModals.tsx` & `POST /api/tasks/batch`)**: Đọc file `.xlsx` ngay trên trình duyệt bằng SheetJS, ánh xạ tự động các cột tiếng Việt/tiếng Anh và tạo hàng loạt công việc.
2. **Thuật toán Fractional Positioning & Khóa Lạc quan (`@Version`)**:
   - Trong `TaskService.moveTask` (`TaskService.java:130-153`):
     - Cột rỗng: `position = 1.0`
     - Kéo lên đầu cột: `position = nextPosition - 1.0` (chống suy biến chia đôi về 0)
     - Kéo xuống cuối cột: `position = prevPosition + 1.0`
     - Chèn vào giữa 2 thẻ: `position = (prevPosition + nextPosition) / 2.0`
   - Tích hợp `@Version private Long version` trong `TaskEntity.java:54-56` để chống ghi đè khi hai người cùng kéo thả một thẻ.
3. **Các Bộ lập lịch Tự động (Background Schedulers)**:
   - `PositionReindexScheduler.java`: Chạy định kỳ mỗi 10 phút, kiểm tra nếu khoảng cách vị trí giữa 2 thẻ liền kề `< 1e-6` thì tự động đánh lại tọa độ `1000.0, 2000.0, 3000.0...` và phát sóng sự kiện WebSocket `REINDEX_POSITIONS`.
   - `TaskDeadlineReminderScheduler.java`: Chạy mỗi 1 phút, tìm các công việc chưa hoàn thành có `dueDate` trong vòng 24 giờ tới (`reminded = false`) để gửi thông báo in-app `DEADLINE` kèm email nhắc hạn, đồng thời tự động reset `reminded = false` nếu công việc được mở lại từ `DONE` hoặc thay đổi hạn chót.

### 2.5. Động cơ Trợ lý AI (NVIDIA Nemotron 3 Ultra) & Hàng đợi Redis Queue (`ai/*`, `AiReportModal.tsx`)
1. **OpenRouter Client & Xử lý hậu kỳ (`OpenRouterServiceClient.java`)**:
   - Kết nối tới mô hình `nvidia/nemotron-3-ultra-550b-a55b:free` qua OpenRouter API.
   - Tự động loại bỏ chuỗi suy luận `<think>...</think>` của mô hình Reasoning và bóc tách mảng JSON an toàn (có Regex fallback khi AI trả về danh sách dạng gạch đầu dòng).
2. **Báo cáo Kiểm toán & Quản trị Dự án PMO 5 Phân hệ (`AiService.generateDailyProjectSummary` & `AiReportModal.tsx`)**:
   - Tổng hợp số liệu thực tế của dự án và nhật ký hoạt động (`task_logs`) trong 24 giờ qua.
   - Yêu cầu AI sinh báo cáo cấu trúc JSON gồm đúng 5 phần chuyên sâu kèm dữ liệu vẽ **6 loại biểu đồ trực quan bằng SVG/CSS thuần** (`DoughnutChart`, `BarChart`, `HorizontalBarChart`, `RadarChart`, `StackedBarChart`, `LineChart`), tích hợp thư viện `jsonrepair` ở Frontend để tự phục hồi nếu JSON từ AI bị lỗi cú pháp nhẹ, và hỗ trợ in/xuất báo cáo ra PDF.
3. **Phân rã Công việc Con (AI Subtasks - Đồng bộ & Bất đồng bộ)**:
   - **Luồng Bất đồng bộ qua Redis Queue**: `POST /api/tasks/{id}/ai-subtasks` đẩy `AiJob` vào hàng đợi Redis `ai-subtasks-queue` (`LPUSH`) và trả về ngay `HTTP 202 Accepted`. `AiWorker.java` chạy nền (`BRPOP`), gọi AI kèm cơ chế **Retry 3 lần**, lưu subtasks vào DB và bắn sự kiện WebSocket `AI_SUBTASKS_COMPLETED`.
   - **Luồng Gợi ý có chọn lọc**: `POST /api/tasks/{id}/suggest-subtasks` trả về danh sách gợi ý để người dùng tick chọn chỉnh sửa trên `AiSubtaskModal` trước khi lưu hàng loạt (`POST /api/tasks/{id}/batch-subtasks`).
4. **Tìm kiếm Thông minh theo Ngữ nghĩa (`POST /api/ai/project/{projectId}/smart-search`)**:
   - Cho phép người dùng tìm công việc bằng câu hỏi tự nhiên, trả về danh sách công việc kèm điểm số phù hợp (`relevanceScore` từ 0.0 đến 1.0) và lời giải thích (`reason`).

### 2.6. Thảo luận Đa tầng, Redis Presence Detection, Phòng Chat & Kho Tài liệu MinIO (`comments/*`, `chat/*`, `minio/*`)
1. **Thảo luận công việc (`CommentService.java`, `TaskDiscussion.tsx`)**:
   - Hỗ trợ bình luận gốc và trả lời lồng nhau (gom nhóm tối đa 20 tầng về dưới bình luận gốc), chỉnh sửa, xóa, thả tim (`comment_likes`) và xem danh sách người đã thả tim.
   - Hỗ trợ đính kèm tệp trực tiếp từ máy tính hoặc chọn từ Kho tài liệu chung của Dự án/Workspace.
   - **Tối ưu chống spam thông báo qua Redis Presence (`task:viewers:{taskId}`)**: Khi người dùng đang mở tab thảo luận của một công việc, Frontend gửi heartbeat mỗi 10 giây (`POST /api/comments/task/{taskId}/viewing?viewing=true`) để lưu `userId` vào Redis Set với TTL 15 giây; những ai đang mở xem trực tiếp sẽ không bị bắn thông báo trùng lặp.
2. **Phòng Chat Nhóm Thời gian thực (`ChatController.java`, `ChatWidget.tsx`)**:
   - Chuyển đổi tức thì giữa phòng chat chung của Workspace và phòng chat của từng Dự án.
   - Giao diện hỗ trợ thu nhỏ thành bong bóng kéo thả tự do hoặc ghim cố định thành thanh bên (docked sidebar), hỗ trợ trả lời tin nhắn, thả tim, thu hồi tin nhắn, đính kèm tệp và âm báo Web Audio API.
3. **Kho Tài liệu Đa tầng & Lưu trữ MinIO (`MinioService.java`, `WorkspaceDocumentExplorer.tsx`, `ProjectFilesManager.tsx`)**:
   - Quản lý cây thư mục đệ quy (`parent_id`) và tệp tin ở cả 3 cấp: **Workspace**, **Project**, và **Task**; kèm API tổng hợp toàn bộ tài liệu mà người dùng có quyền truy cập (`GET /api/workspaces/{id}/all-accessible-documents`).
   - Tự động khởi tạo bucket `smartmanager` trên MinIO, phân tách quyền đọc công khai cho `images/*` và chế độ riêng tư (cấp **Presigned URL 15 phút**) cho `documents/*`, chặn 12 đuôi tệp thực thi nguy hiểm.

### 2.7. Cổng Thanh toán Đa kênh, Admin Portal, Đa ngôn ngữ & CI/CD (`payments/*`, `admin/*`, `i18n.tsx`)
- **Thanh toán & Quản lý Gói VIP**:
  - Hỗ trợ tạo đơn nâng cấp gói `PRO` / `ENTERPRISE` theo chu kỳ Tháng / Năm, áp mã giảm giá `HOMIX2026` (-20%), ký và đối soát chữ ký số **HMAC-SHA512** của VNPay, tạo mã **VietQR**, tích hợp **PayPal Smart Buttons**, gửi email hóa đơn HTML tự động và lập lịch hạ cấp khi hết hạn (`SubscriptionExpirationScheduler`).
- **Trang Quản trị Hệ thống (`/admin`)**:
  - Thống kê KPI doanh thu, tổng số người dùng theo từng gói, quản lý danh sách người dùng, nâng/hạ gói VIP và quyền System Admin, xem lịch sử giao dịch và xuất báo cáo Excel (`.xlsx`).
- **Giao diện Song ngữ & Chống chớp sáng (FOUC Prevention)**:
  - Bộ từ điển `client/src/lib/i18n.tsx` hỗ trợ chuyển đổi Tiếng Việt (`vi`) và Tiếng Anh (`en`), kết hợp script đồng bộ theme Sáng/Tối trong `layout.tsx`.
- **Đường ống CI/CD (`.github/workflows/ci-cd.yml`)**:
  - Tự động dựng container PostgreSQL 15 & Redis 7, chạy kiểm tra `init-db/schema.sql`, thực thi `./gradlew test` + `bootJar` cho Backend và `npm run lint` + `npm run build` cho Frontend.

---

## 3. PHẦN II: DỰ ÁN CÒN THIẾU NHỮNG GÌ? (CÁC TÍNH NĂNG GIẢ LẬP, BỎ DỞ HOẶC CHƯA ĐỒNG BỘ)

Dưới đây là các tính năng **đã có mặt trên giao diện hoặc trong tài liệu nhưng thực chất đang là dữ liệu giả (mock/hardcode) hoặc chưa được nối với Backend**:

### 3.1. Chức năng Đổi mật khẩu trong trang Hồ sơ cá nhân là giả lập 100% (Không gọi API)
- **Vị trí**: `client/src/app/profile/page.tsx` (dòng `146–169`) và `server/src/main/java/com/example/smartmanager/users/UserController.java`.
- **Chi tiết**: Hàm `handleChangePassword` chỉ kiểm tra `newPassword.length < 6` và `newPassword !== confirmPassword` ở phía trình duyệt, sau đó chạy `setTimeout(..., 1000)` rồi hiển thị thông báo *"Đã bảo mật và đổi mật khẩu tài khoản thành công!"* mà **hoàn toàn không gọi bất kỳ API nào**. Ở phía Backend (`UserController.java`) cũng chưa có API đổi mật khẩu.

### 3.2. Luồng Thanh toán Thẻ Tín Dụng (`CREDIT_CARD`) bị bỏ dở & Lỗi tính giá Gói Năm / PayPal
- **Vị trí**: `client/src/app/checkout/page.tsx` (dòng `51–66`, `160`, `440–547`).
- **Chi tiết**:
  1. **Tab Thẻ Quốc Tế (`CREDIT_CARD`)**: Giao diện có 4 ô nhập thông tin thẻ (`cardNumber`, `cardExpiry`, `cardCvc`, `cardName` ở dòng `440–497`), nhưng **không có nút Submit thanh toán thẻ**, dữ liệu nhập vào không được xử lý, và cột bên phải (dòng `500–547`) lại hiển thị mã QR quét chuyển khoản giống tab VNPay.
  2. **Sai lệch gấp 12 lần giá hiển thị Gói Năm (`annual`) giữa Frontend và Backend**:
     - Tại `checkout/page.tsx` (dòng `62–64`), khi người dùng chọn chu kỳ `annual`, biến `basePrice` hiển thị trên giao diện chỉ lấy đơn giá 1 tháng (`159.000 VNĐ` cho PRO, `399.000 VNĐ` cho ENTERPRISE) mà **quên nhân với 12 tháng**.
     - Trong khi đó, tại `PaymentService.java` (dòng `58, 63`), Backend tính tổng tiền đơn hàng năm là `159000L * 12 = 1.908.000 VNĐ` và `399000L * 12 = 4.788.000 VNĐ`. Người dùng nhìn thấy trên web báo giá `159.000đ` nhưng khi bấm sang cổng VNPay hoặc quét QR lại bị thu `1.908.000đ`.
  3. **Giá thanh toán PayPal (USD) bị gán cố định**:
     - Tại `checkout/page.tsx` (dòng `160` và `397`), số tiền PayPal bị gán cứng là `'7.99'` USD (PRO) hoặc `'19.99'` USD (ENTERPRISE), không thay đổi theo chu kỳ Tháng/Năm và không giảm 20% khi người dùng áp dụng mã giảm giá `HOMIX2026`.

### 3.3. Tab "Hạ Tầng & Server" trong Admin Portal là HTML tĩnh (Hardcoded Mock Data)
- **Vị trí**: `client/src/app/admin/page.tsx` (dòng `851–903`).
- **Chi tiết**: Toàn bộ các chỉ số trạng thái `"Spring Boot 3.x - Running on Port 8000"`, `"PostgreSQL 15 - Port 5433 (Healthy)"`, `"MinIO Storage - Port 9000"`, `"Redis 7 Alpine - Port 6379 (Active)"` đều là văn bản tĩnh viết cứng trong code, không gọi API kiểm tra sức khỏe thực tế của hệ thống.

### 3.4. Hardcode tên cá nhân & trạng thái trong Báo cáo AI PMO (`AiReportModal.tsx`)
- **Vị trí**: `client/src/components/kanban/AiReportModal.tsx` (dòng `216` và `286–287`).
- **Chi tiết**:
  - Dòng `216`: Ghi cứng chuỗi `"Chủ nhiệm: Ngô Hòa My • Ngày lập: ..."` trên phần đầu bản báo cáo của mọi dự án, thay vì hiển thị tên chủ dự án hoặc người đang xuất báo cáo.
  - Dòng `286–287`: Ô chỉ số thứ 4 luôn hiển thị cứng `"Ổn định"` thay vì tính toán từ dữ liệu nhật ký hoạt động.

### 3.5. Thiếu cơ chế cấp mới Presigned URL cho Tài liệu MinIO (Tất cả link tài liệu bị hỏng sau 15 phút)
- **Vị trí**: `MinioService.java` (dòng `96–116, 154`), `UploadController.java` (dòng `58–67`), `client/src/lib/api.ts` (dòng `275–276`).
- **Chi tiết**:
  - Khi người dùng tải tài liệu lên qua `POST /api/upload/file`, `MinioService.uploadFile` trả về một Presigned URL có hiệu lực **15 phút**, và Frontend lưu chuỗi URL tạm thời này vào cột `url` trong CSDL (`workspace_files`, `project_files`, `task_files`).
  - Sau 15 phút kể từ lúc tải lên, toàn bộ các đường dẫn lưu trong CSDL đều **hết hạn chữ ký (`403 Forbidden`)** và không thể tải về hay xem trước được nữa.
  - Hàm `api.getPresignedUrl` trong `client/src/lib/api.ts:275` đã được khai báo nhưng **không được gọi ở bất kỳ đâu**, đồng thời truyền query param `?url=...` không khớp với `@RequestParam("objectName")` trong `UploadController.java:60`.

### 3.6. Thiếu luồng Quên mật khẩu (Forgot Password) & Email nhắc gia hạn VIP chưa được kích hoạt
- **Quên mật khẩu**: Trang `/login` chưa có tính năng khôi phục mật khẩu qua email.
- **Email nhắc sắp hết hạn VIP**: Hàm `EmailService.sendVipExpirationReminderEmail` (`EmailService.java:61-90`) đã được viết hoàn chỉnh nhưng chưa được gọi trong `SubscriptionExpirationScheduler.java`.
- **Lưu ý về Tìm kiếm thông minh AI (RAG / pgvector)**: Hệ thống không sử dụng `pgvector` hay Vector Embeddings mà sử dụng kỹ thuật **In-Context LLM Reranking** (đưa danh sách task của dự án vào prompt để LLM chấm điểm `relevanceScore`). Cách làm này hoạt động tốt với dự án dưới vài trăm tasks nhưng cần lưu ý khi mô tả trong báo cáo học thuật để tránh nhầm lẫn với Vector Database.

---

## 4. PHẦN III: CÁC ĐIỂM CẦN CẢI THIỆN (LỖ HỔNG BẢO MẬT, LỖI LOGIC, HIỆU NĂNG & CHẤT LƯỢNG MÃ)

### 4.1. Các lỗ hổng bảo mật cần vá ngay (Critical / High)

1. **Lỗ hổng Bypass Thanh toán để nâng cấp gói VIP miễn phí (`PaymentController.java`)**:
   - **Vị trí**: `PaymentController.java` dòng `48–85` (`POST /api/payments/confirm-payment`), dòng `160–182` (`/momo/ipn`), dòng `184–203` (`/paypal/capture`).
   - **Nguyên nhân**:
     - Tại `/confirm-payment` (dòng `66`): Hệ thống chỉ kiểm tra chữ ký `verifyVnPayHash` **nếu** trong request body có chứa key `vnp_SecureHash` (`if (request.containsKey("vnp_SecureHash") && ...)`). Bất kỳ người dùng nào chỉ cần gọi `/create-order` lấy `orderId`, rồi gọi tiếp `POST /api/payments/confirm-payment` với body `{"orderId": "<id>"}` (không gửi `vnp_SecureHash`), server sẽ bỏ qua bước kiểm tra chữ ký và gọi thẳng `confirmAndCompleteOrder(orderId)` để kích hoạt VIP!
     - Đồng thời, trên Frontend (`checkout/page.tsx:92`), khi VNPay redirect về trình duyệt, code chỉ gửi `{ transactionId: vnpTxnRef }` lên `/confirm-payment` mà không gửi các tham số `vnp_*` và `vnp_SecureHash`.
     - Tại `/momo/ipn` (được mở `permitAll()` trong `SecurityConfig.java:52`): Chỉ kiểm tra `signature` khác rỗng chứ không tính toán HMAC để đối soát chữ ký thực tế.
     - Tại `/paypal/capture`: Không kiểm tra đơn hàng có thuộc về `userPrincipal` đang đăng nhập hay không và chưa gọi REST API của PayPal để xác minh trạng thái thanh toán.
   - **Giải pháp**:
     - Bắt buộc đối soát chữ ký số `vnp_SecureHash` đối với mọi giao dịch VNPay (truyền toàn bộ query params từ return URL về backend), và chỉ cho phép `System Admin` xác nhận thủ công bằng `orderId` khi đối soát sao kê ngân hàng.

2. **Lỗ hổng Lộ mật khẩu băm (`passwordHash`) qua API xem danh sách người thích bình luận (`UserEntity.java` & `CommentController.java`)**:
   - **Vị trí**: `UserEntity.java` dòng `24`, `CommentController.java` dòng `66–76, 92–99`, `CommentService.java` dòng `456–463`.
   - **Nguyên nhân**:
     - `CommentService.getCommentLikes` trả về trực tiếp `List<UserEntity>`, nhưng trường `passwordHash` trong `UserEntity.java` **không có annotation `@JsonIgnore`**. Khi gọi `GET /api/comments/{id}/likes`, toàn bộ chuỗi băm BCrypt mật khẩu của những người đã thả tim bình luận bị trả về trong JSON response!
     - Ngoài ra, hai endpoint `PATCH /api/comments/{id}/like` và `GET /api/comments/{id}/likes` chưa có `@PreAuthorize` kiểm tra quyền truy cập vào dự án/công việc chứa bình luận đó.
   - **Giải pháp**: Thêm `@JsonIgnore` vào `UserEntity.passwordHash`, trả về DTO rút gọn (chỉ gồm `id`, `fullname`, `email`, `avatarUrl`) và bổ sung kiểm tra quyền thành viên dự án.

3. **Lỗ hổng IDOR (Insecure Direct Object Reference) khi xóa File, Thư mục & Vai trò tùy chỉnh**:
   - **Vị trí**:
     - `ProjectController.java`: `deleteProjectFile` (dòng `107–116`), `deleteProjectFolder` (dòng `146–157`)
     - `WorkspaceController.java`: `deleteWorkspaceFolder` (dòng `119–130`), `deleteWorkspaceFile` (dòng `154–165`)
     - `TaskController.java`: `deleteTaskFile` (dòng `224–233`)
     - `WorkspaceRoleController.java`: `updateRole` (dòng `104–135`), `deleteRole` (dòng `137–157`)
     - `UploadController.java`: `getPresignedUrl` (dòng `58–67`)
   - **Nguyên nhân**: `@PreAuthorize` kiểm tra quyền của người dùng dựa trên `#projectId` hoặc `#workspaceId` truyền trên URL, nhưng khi gọi xuống Service để xóa/sửa `fileId`, `folderId`, hoặc `roleId`, Service lại xóa thẳng theo ID mà **không kiểm tra xem bản ghi đó có thực sự thuộc về `projectId`/`workspaceId` trên URL hay không**. Một người dùng tạo một Workspace nháp (họ là Admin của Workspace nháp đó) có thể truyền `fileId`/`folderId`/`roleId` của Workspace khác vào URL của mình để xóa dữ liệu của người khác.
   - **Giải pháp**: Kiểm tra `entity.getWorkspaceId().equals(workspaceId)` / `entity.getProjectId().equals(projectId)` trước khi thao tác, đồng thời gọi `minioService.deleteObject(...)` để xóa tệp vật lý trên MinIO.

4. **Lỗ hổng Xác thực Google OAuth2 thiếu kiểm tra `aud` (Audience / Client ID) (`AuthService.java`)**:
   - **Vị trí**: `AuthService.java` dòng `90–96`.
   - **Nguyên nhân**: Khi xác thực `id_token` với Google, code chỉ kiểm tra `tokenInfo.containsKey("email")` mà không đối chiếu trường `aud` với `GOOGLE_CLIENT_ID` của hệ thống.
   - **Giải pháp**: Kiểm tra `aud` khớp với Client ID đã cấu hình và `email_verified` là `true`.

5. **Giả mạo IP qua `X-Forwarded-For` trên `RateLimitingFilter.java`**:
   - **Vị trí**: `RateLimitingFilter.java` dòng `38–66`.
   - **Nguyên nhân**: Bộ lọc tin tưởng hoàn toàn vào header `X-Forwarded-For` từ client, cho phép kẻ tấn công đổi IP giả mỗi request để vượt qua giới hạn 15 request AI/phút. Ngoài ra, lệnh `increment` và `expire` tách rời nhau không nguyên tử (non-atomic).
   - **Giải pháp**: Kết hợp giới hạn theo `AuthenticationPrincipal` (User ID) hoặc `request.getRemoteAddr()`, và luôn kiểm tra nếu `redisTemplate.getExpire(key) == -1` thì đặt lại TTL.

---

### 4.2. Các lỗi logic nghiệp vụ ở Backend & Frontend (Medium)

1. **Lỗi Kéo-Thả thẻ Kanban từ trên xuống dưới trong cùng một cột (`project/[projectId]/page.tsx`)**:
   - **Vị trí**: `client/src/app/project/[projectId]/page.tsx` dòng `1402–1432` (`handleDropOnCard`).
   - **Nguyên nhân**: Khi kéo một thẻ từ vị trí `0` thả lên thẻ ở vị trí `1` trong cùng một cột, danh sách `columnTasks` vẫn chứa thẻ đang kéo ở vị trí `0`. Do đó `targetIdx` là `1`, `nextPosition = columnTasks[1].position`, và `prevPosition = columnTasks[targetIdx - 1].position` lại lấy đúng `columnTasks[0].position` (chính là vị trí cũ của thẻ đang kéo!). Kết quả là Backend đặt thẻ vào giữa vị trí 0 và vị trí 1, khiến thẻ không thể di chuyển xuống dưới thẻ liền kề.
   - **Giải pháp**: Loại bỏ thẻ đang kéo khỏi mảng `columnTasks` (hoặc kiểm tra hướng kéo xuống/kéo lên) trước khi xác định `prevPosition` và `nextPosition`, kết hợp cập nhật giao diện tức thì (Optimistic UI Update).

2. **Bất đồng bộ chữ Hoa/Thường trên kênh WebSocket Chat (`useProjectSocket.ts` vs `ChatController.java`)**:
   - **Vị trí**: `ChatController.java` (dòng `59, 84`) phát tin nhắn tới `/topic/chat/WORKSPACE/{id}` và `/topic/chat/PROJECT/{id}` (viết HOA), trong khi `useProjectSocket.ts` (dòng `55`) lại đăng ký lắng nghe `/topic/chat/project/{id}` (viết thường).
   - **Giải pháp**: Chuẩn hóa thống nhất chữ HOA (`WORKSPACE` / `PROJECT`) hoặc chữ thường ở cả Backend và Frontend.

3. **Lỗi chặn mời thành viên vào Dự án thứ 2 trong cùng một Workspace (`NotificationService.java`)**:
   - **Vị trí**: `NotificationService.java` dòng `132–141`.
   - **Nguyên nhân**: Khi mời một người dùng vào `PROJECT`, hệ thống lại kiểm tra sự tồn tại của họ trong bảng `workspace_members` thay vì `project_members`. Vì khi người dùng nhận lời mời vào Dự án A trước đó, hệ thống đã tự thêm họ vào `workspace_members` với quyền `VIEWER` (dòng `214`), nên khi Admin muốn mời tiếp họ vào Dự án B trong cùng Workspace thì bị báo lỗi *"Người dùng đã có quyền truy cập dự án này"*.
   - **Giải pháp**: Khi `targetType` là `PROJECT`, chỉ kiểm tra trong `projectMemberRepository.findById(new ProjectMemberId(targetUuid, invitee.getId()))`, đồng thời kiểm tra tránh tạo lời mời `PENDING` trùng lặp.

4. **Lỗi đọc sai tên trường và `@Async` tự gọi nội bộ trong `EmailWorker.java`**:
   - **Vị trí**: `EmailWorker.java` dòng `61, 67, 77` và `EmailJob.java` dòng `16`.
   - **Nguyên nhân**: Trong `EmailJob`, trường lưu email người mời tên là `inviterEmail`, nhưng khi `EmailWorker` đọc từ Map lại lấy `map.get("inviterName")`. Hơn nữa, `this.processEmailJob(job)` được gọi trực tiếp bên trong cùng class `EmailWorker` nên Spring AOP proxy bị bỏ qua, khiến `@Async` không có tác dụng.
   - **Giải pháp**: Đọc đúng khóa `inviterEmail` và tách lời gọi sang `EmailService` để `@Async` hoạt động đúng chuẩn.

5. **Lỗi mất toàn bộ chữ in đậm (`**bold**`) trong Báo cáo AI PMO (`AiReportModal.tsx`)**:
   - **Vị trí**: `client/src/components/kanban/AiReportModal.tsx` dòng `906–977`.
   - **Nguyên nhân**: Hàm `renderCleanMarkdown` gọi `.replace(/[#*`~_]/g, '')` xóa hết ký tự `*` trước khi truyền chuỗi vào `parseBoldText` (`text.split('**')`), khiến toàn bộ chữ in đậm trong báo cáo AI bị mất định dạng.
   - **Giải pháp**: Giữ lại cụm `**` khi làm sạch chuỗi hoặc gọi `parseBoldText` trước khi xóa các ký tự `*` đơn lẻ.

6. **Lỗi phân quyền `VIEWER` và bảo vệ `Owner` ở một số điểm**:
   - `ChatController.java` (dòng `40, 65`) và `ChatWidget.tsx` (dòng `75`) chưa chặn `VIEWER` gửi tin nhắn/tệp đính kèm.
   - `KanbanHeader.tsx` (dòng `168–176`) chưa ẩn nút "Nhập từ Excel" đối với người không có quyền `canCreateTask`.
   - `WorkspaceDocumentExplorer.tsx` (dòng `74–96, 178`) chưa kiểm tra quyền của người dùng hiện tại trước khi hiển thị nút Tải tệp, Tạo thư mục và Xóa tệp.
   - `WorkspaceRoleController.updateMemberRole` (`PUT /api/workspaces/{workspaceId}/members/{userId}/role`, dòng `202–227`) thiếu bước kiểm tra bảo vệ chủ sở hữu Workspace (`workspace.getOwnerId()`) và thiếu đồng bộ xuống `project_members`.

---

### 4.3. Sai khác giữa `init-db/schema.sql` và JPA Entities

1. **Kiểu dữ liệu Thời gian (`TIMESTAMP WITH TIME ZONE` vs `LocalDateTime`)**:
   - `init-db/schema.sql` khai báo tất cả các cột thời gian là `TIMESTAMP WITH TIME ZONE` (`TIMESTAMPTZ`), trong khi các lớp `*Entity.java` sử dụng `java.time.LocalDateTime` (ánh xạ mặc định sang `TIMESTAMP WITHOUT TIME ZONE`).
2. **Thiếu `@PreUpdate` trên 4 Entity có cột `updated_at`**:
   - `UserEntity`, `WorkspaceEntity`, `PaymentOrderEntity` có `@PreUpdate`, nhưng `ProjectEntity`, `TaskEntity`, `CommentEntity`, `InvitationEntity` chưa có `@PreUpdate` để đồng bộ trường `updatedAt` ở tầng ứng dụng.
3. **Thông báo lỗi kích thước tệp không khớp cấu hình (`GlobalExceptionHandler.java`)**:
   - `application.yml` (dòng `37–38`) cho phép tải tệp tối đa `50MB`, nhưng `GlobalExceptionHandler.java` (dòng `17`) lại trả về thông báo cứng *"Dung lượng tối đa cho phép là 10MB"*.

---

### 4.4. Tối ưu hiệu năng, Truy vấn N+1 & Ranh giới Transaction

1. **Triệt tiêu các điểm nghẽn truy vấn $N+1$ (N+1 Query Bottlenecks)**:
   - `WorkspaceService.getAllAccessibleDocuments` (`WorkspaceService.java:359-431`): Đang lặp qua từng Project và từng Task để truy vấn file riêng lẻ. Cần gom danh sách `projectIds` và `taskIds` để gọi 1 lần `findByProjectIdIn` và `findByTaskIdIn`.
   - `ChatService.getMessageHistory` (`ChatService.java:45-62`): Đang gọi `userRepository.findById` cho từng tin nhắn. Cần gom `Set<UUID> senderIds` và gọi `userRepository.findAllById(senderIds)`.
   - `NotificationService.getUserNotifications` & `markAllAsRead` (`NotificationService.java:39-70`): Nên gom nhóm truy vấn `invitationRepository.findAllById` và dùng câu lệnh `UPDATE` hàng loạt khi đánh dấu đã đọc tất cả.
   - `CommentService.enrichCommentsBatch` (`CommentService.java:293-295`): Đang gọi `projectMemberRepository.findById` bên trong vòng lặp bình luận; nên tải trước danh sách thành viên dự án vào `Map<UUID, String>` ngoài vòng lặp.
   - `AuthService.initSystemAdmin` (`AuthService.java:65-77`): Thay `userRepository.findAll()` bằng `userRepository.findByEmail(...)` cho 2 email quản trị.
2. **Tách các tác vụ gọi API ngoài / SMTP ra khỏi `@Transactional`**:
   - Không mở `@Transactional` giữ kết nối DB trong lúc gọi OpenRouter API (`TaskService.generateAiSubtasks`) hoặc trong vòng lặp gửi email SMTP (`TaskDeadlineReminderScheduler`).
   - Sử dụng `saveAll()` khi lưu hàng loạt công việc/subtasks thay vì gọi `save()` từng bản ghi trong vòng lặp.

---

### 4.5. Cải thiện Kiến trúc Frontend, UI/UX, Đa ngôn ngữ & Accessibility

1. **Chia nhỏ State ở 2 trang lớn (`project/[projectId]/page.tsx` & `workspace/[workspaceId]/page.tsx`)**:
   - Dù đã tách các component con ra `components/kanban/*` và `components/workspace/*`, file `project/[projectId]/page.tsx` vẫn còn dài `1.758 dòng` với hơn `50 useState`, khiến toàn bộ bảng Kanban bị re-render mỗi khi gõ phím trong Drawer chi tiết công việc. Nên chuyển state của Drawer/Discussion/Modals vào trong chính các component con đó.
   - Dọn dẹp 2 file wrapper thừa chỉ có 4–5 dòng (`TaskDetailModal.tsx`, `AiSearchModal.tsx`) và đoạn mã chết `showProfileModal` trong `Sidebar.tsx` (dòng `826–875`).
2. **Đưa các khóa cấu hình Client ID ra biến môi trường**:
   - Thay thế `client_id` Google OAuth đang viết cứng trong `login/page.tsx:70`, `register/page.tsx:55` và PayPal `clientId` trong `checkout/page.tsx:129, 386` bằng `process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID` và `process.env.NEXT_PUBLIC_PAYPAL_CLIENT_ID`.
3. **Đồng bộ giao diện Sáng/Tối (Light/Dark Mode) & Hộp thoại thông báo**:
   - Sửa các class màu chữ cố định `text-zinc-100`, `text-zinc-200`, `text-zinc-300` trong `WorkspaceModals.tsx` (dòng `863, 911, 949, 1059`) sang biến màu thích ứng (`text-heading`, `text-foreground`, `text-secondary`) để không bị mờ chữ khi chuyển sang chế độ Sáng (Light Mode).
   - Thay các lệnh `window.alert()` / `window.confirm()` còn sót lại ở `page.tsx`, `checkout/page.tsx`, `notifications/page.tsx`, `ChatWidget.tsx` bằng hệ thống Modal/Toast đồng nhất.
   - Bổ sung từ khóa đa ngôn ngữ (`t(...)`) cho các chuỗi tiếng Việt còn viết cứng trong `TaskDetailDrawer.tsx`, `TaskDiscussion.tsx`, `ProjectFilesManager.tsx`, `profile/page.tsx`, `admin/page.tsx`.

---

### 4.6. Đánh giá & Cải thiện Bộ Kiểm thử Tự động (`src/test`)

- **Hiện trạng**: Dự án có 11 lớp kiểm thử JUnit 5 (`AdminServiceTest`, `AiWorkerTest`, `OpenRouterServiceClientTests`, `AuthServiceTest`, `JwtTokenProviderTests`, `SecurityServiceTest`, `ChatServiceTests`, `PaymentSecurityTest`, `PaymentServiceTest`, `TaskServiceTests`, `SmartManagerApplicationTests`).
- **Điểm cần khắc phục**:
  1. Hai lớp `SmartManagerApplicationTests` và `JwtTokenProviderTests` sử dụng `@SpringBootTest` nạp toàn bộ context mà không có cấu hình mock hoặc `application-test.yml`, dẫn đến phụ thuộc cứng vào PostgreSQL (`5433`), Redis (`6379`) và MinIO (`9000`) đang chạy, đồng thời kích hoạt thật các Scheduler và Worker khi chạy test.(`JwtTokenProviderTests` có thể chuyển sang unit test thuần không cần `@SpringBootTest` để chạy tức thì).
  2. Bổ sung Unit Test cho các Service quan trọng chưa có test: `WorkspaceService` (kiểm tra quota 3 workspaces), `ProjectService` (kiểm tra quota 5 projects & phê duyệt xóa dự án), `CommentService` (gom nhóm bình luận cây & Redis presence), `NotificationService` (mời thành viên & duyệt rời nhóm), và `AiService`.

---

## 5. BẢNG TỔNG HỢP ƯU TIÊN HÀNH ĐỘNG (ACTIONABLE ROADMAP)

| Mức ưu tiên | Hạng mục công việc | Tệp tin tác động chính | Độ khó |
| :---: | :--- | :--- | :---: |
| **P0 (Khẩn cấp)** | Vá lỗ hổng bypass thanh toán `/confirm-payment` & đồng bộ giá gói Năm (`* 12`) trên trang Checkout | `PaymentController.java`, `checkout/page.tsx` | Thấp |
| **P0 (Khẩn cấp)** | Thêm `@JsonIgnore` cho `UserEntity.passwordHash` & kiểm tra quyền trên API like bình luận | `UserEntity.java`, `CommentController.java`, `CommentService.java` | Rất thấp |
| **P0 (Khẩn cấp)** | Khắc phục lỗi hết hạn Presigned URL MinIO sau 15 phút cho toàn bộ tài liệu | `MinioService.java`, `UploadController.java`, `WorkspaceService.java`, `ProjectService.java`, `TaskService.java` | Trung bình |
| **P1 (Cao)** | Hiện thực hóa API & giao diện Đổi mật khẩu thật trên trang Hồ sơ cá nhân | `UserController.java`, `AuthService.java`, `api.ts`, `profile/page.tsx` | Thấp |
| **P1 (Cao)** | Sửa lỗi kéo thả thẻ Kanban xuống dưới trong cùng 1 cột (`handleDropOnCard`) | `client/src/app/project/[projectId]/page.tsx` | Thấp |
| **P1 (Cao)** | Sửa lỗi mất chữ in đậm `**bold**` & bỏ tên hardcode trong Báo cáo AI PMO | `client/src/components/kanban/AiReportModal.tsx` | Rất thấp |
| **P1 (Cao)** | Chống IDOR khi xóa File/Folder/Role & sửa lỗi mời thành viên vào dự án thứ 2 | `ProjectService.java`, `WorkspaceService.java`, `WorkspaceRoleController.java`, `NotificationService.java` | Trung bình |
| **P2 (Trung bình)** | Đồng bộ chữ HOA/thường topic WebSocket Chat & chặn quyền `VIEWER` nhắn tin / nhập Excel | `useProjectSocket.ts`, `ChatWidget.tsx`, `ChatController.java`, `KanbanHeader.tsx` | Thấp |
| **P2 (Trung bình)** | Khắc phục truy vấn $N+1$ trong `getAllAccessibleDocuments`, `ChatService`, `NotificationService` | `WorkspaceService.java`, `ChatService.java`, `NotificationService.java`, `CommentService.java` | Trung bình |
| **P3 (Hoàn thiện)** | Sửa màu chữ Light Mode trong `WorkspaceModals.tsx`, tách `JwtTokenProviderTests` khỏi DB thật & bổ sung Unit Tests | `WorkspaceModals.tsx`, `JwtTokenProviderTests.java`, `src/test/**` | Thấp |
