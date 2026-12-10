# 📋 BÁO CÁO KIỂM TOÁN & ĐÁNH GIÁ KỸ THUẬT TOÀN DIỆN DỰ ÁN HOMIX v2.0 (SMART PROJECT MANAGER)

> Bản báo cáo đầy đủ cũng được lưu tại thư mục gốc của dự án: [`BAO_CAO_DANH_GIA_DU_AN.md`](../../BAO_CAO_DANH_GIA_DU_AN.md).

- **Ngày thực hiện kiểm toán:** 26/10/2026
- **Phạm vi rà soát:** 100% mã nguồn và tài liệu dự án (`e:\Embe\KL`), bao gồm:
  - **Hạ tầng & CSDL:** `docker-compose.yml`, `.github/workflows/ci-cd.yml`, `init-db/schema.sql` (21 bảng thực thể + 1 bảng tập hợp + 19 indexes).
  - **Backend (`server/`):** `build.gradle`, `application.yml`, **88 tệp mã nguồn Java** trong `src/main/java/com/example/smartmanager/**` và **11 tệp kiểm thử JUnit 5** trong `src/test/java/com/example/smartmanager/**`.
  - **Frontend (`client/`):** `package.json`, `next.config.ts`, **35 tệp TypeScript/React** trong `src/app/**`, `src/components/**`, `src/hooks/**`, `src/lib/**`.
  - **Tài liệu Thiết kế & Khóa luận (`docs/`):** `functional_spec.md`, `project_roadmap.md`, `KE_HOACH_HOAN_THIEN_HOMIX_V2.md`, `TASKS.md`, `Suon_Bao_Cao.md`, `PROJECT_THESIS_KNOWLEDGE_BASE.md`.

---

## 1. BẢNG TỔNG HỢP MỨC ĐỘ HOÀN THIỆN HIỆN TẠI

| Phân hệ / Khía cạnh | Mức độ hoàn thiện | Đánh giá tóm tắt |
| :--- | :---: | :--- |
| **1. Chức năng Nghiệp vụ (Features)** | **90%** | Đầy đủ các phân hệ lớn: Auth, RBAC 16 quyền, Workspace, Project, Kanban/List View, AI Report 5 phần + 6 loại biểu đồ, AI Subtasks, AI Search, Thảo luận cây, Chat nhóm, Kho tài liệu đa tầng, Thanh toán VIP, Admin Portal, Xuất/Nhập Excel. |
| **2. Kiến trúc & Đồng bộ Real-time** | **85%** | Đã tách các component Kanban/Workspace, gom kết nối WebSocket thành 1 Singleton (`StompConnectionManager`), xử lý hàng đợi Redis (`LPUSH`/`BRPOP`) cho AI và Email, áp dụng Fractional Positioning kèm `@Version`. |
| **3. Bảo mật Hệ thống (Security)** | **65%** | Có nền tảng tốt (BCrypt, JWT Blacklist, Rate Limiter, STOMP Interceptor, VNPay HMAC-SHA512), nhưng còn tồn tại **lỗ hổng bypass thanh toán tại `/confirm-payment`**, **lộ `passwordHash` ở API xem like**, và **IDOR khi xóa file/folder/role**. |
| **4. Hiệu năng & Tối ưu CSDL** | **72%** | Schema 22 bảng chuẩn hóa tốt và có 19 indexes, nhưng một số hàm Service vẫn bị truy vấn $N+1$ (đặc biệt là lấy tài liệu tổng hợp và lịch sử chat) và giữ `@Transactional` khi chờ gọi HTTP AI / SMTP. |
| **5. Kiểm thử & Đảm bảo chất lượng** | **60%** | Có 11 file test JUnit 5 + Mockito và workflow GitHub Actions, nhưng thiếu test cho hơn một nửa số Service/Controller và 2 bài `@SpringBootTest` phụ thuộc cứng vào Docker đang chạy. |

---

## 2. BẢNG TỔNG HỢP ƯU TIÊN HÀNH ĐỘNG (ACTIONABLE ROADMAP)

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

*(Xem chi tiết từng mục, vị trí dòng code và giải pháp kỹ thuật trong tệp [`BAO_CAO_DANH_GIA_DU_AN.md`](../../BAO_CAO_DANH_GIA_DU_AN.md) tại thư mục gốc).*
