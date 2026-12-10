export interface Project {
  id: string;
  name: string;
  description: string;
  workspaceId: string;
  status: string;
  createdAt: string;
}

export interface WorkspaceMember {
  userId: string;
  email: string;
  fullname: string;
  avatarUrl: string | null;
  role: string;
  roleId?: string | null;
  customRoleName?: string | null;
}

export interface CustomRole {
  id: string;
  workspaceId: string;
  name: string;
  description: string;
  permissions: string[];
}

export interface DocFolderItem {
  id: string;
  name: string;
  type: string;
  projectId?: string;
}

export interface DocFileItem {
  id: string;
  name: string;
  url: string;
  size: number;
  type: string;
  source?: string;
  uploaderId?: string;
  uploadedAt?: string;
  createdAt?: string;
}

export interface DeletionRequestItem {
  id: string;
  projectId: string;
  projectName: string;
  requesterId?: string;
  requesterName: string;
  requesterEmail: string;
  reason: string;
  status: string;
  createdAt: string;
}

export const ALL_PERMISSIONS = [
  { key: 'WORKSPACE_VIEW', label: 'Xem Workspace', desc: 'Quyền xem thông tin cơ bản của không gian làm việc.' },
  { key: 'WORKSPACE_UPDATE', label: 'Cập nhật Workspace', desc: 'Chỉnh sửa thông tin, đổi tên, đổi ảnh đại diện không gian.' },
  { key: 'WORKSPACE_DELETE', label: 'Xóa Workspace', desc: 'Quyền xóa hoàn toàn không gian làm việc này.' },
  { key: 'WORKSPACE_MEMBER_INVITE', label: 'Mời thành viên', desc: 'Gửi lời mời tham gia không gian làm việc.' },
  { key: 'WORKSPACE_MEMBER_REMOVE', label: 'Xóa thành viên', desc: 'Trục xuất thành viên khỏi không gian làm việc.' },
  { key: 'WORKSPACE_ROLE_MANAGE', label: 'Quản lý vai trò', desc: 'Tạo, sửa, xóa các vai trò tùy chỉnh và phân quyền.' },
  { key: 'PROJECT_CREATE', label: 'Tạo dự án con', desc: 'Tạo mới dự án trực thuộc không gian này.' },
  { key: 'PROJECT_VIEW', label: 'Xem dự án con', desc: 'Xem danh sách và chi tiết các dự án.' },
  { key: 'PROJECT_UPDATE', label: 'Cập nhật dự án', desc: 'Chỉnh sửa thông tin, cấu hình cài đặt của dự án.' },
  { key: 'PROJECT_DELETE', label: 'Xóa dự án', desc: 'Xóa dự án khỏi không gian làm việc.' },
  { key: 'TASK_CREATE', label: 'Tạo công việc', desc: 'Quyền tạo công việc mới trong các dự án.' },
  { key: 'TASK_VIEW', label: 'Xem công việc', desc: 'Xem chi tiết công việc, bình luận và tiến độ.' },
  { key: 'TASK_UPDATE', label: 'Cập nhật công việc', desc: 'Chỉnh sửa, gán người thực hiện, kéo thả trạng thái công việc.' },
  { key: 'TASK_DELETE', label: 'Xóa công việc', desc: 'Xóa hoàn toàn công việc khỏi dự án.' },
  { key: 'TASK_COMMENT_CREATE', label: 'Viết bình luận', desc: 'Thảo luận và gửi bình luận trong công việc.' },
  { key: 'TASK_COMMENT_DELETE', label: 'Xóa bình luận', desc: 'Quyền xóa bình luận (của chính mình hoặc của người khác).' }
];
