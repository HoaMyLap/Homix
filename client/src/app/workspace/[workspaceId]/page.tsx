'use client';

import React, { useEffect, useState, useRef, useCallback } from 'react';
import { useRouter, useParams } from 'next/navigation';
import Link from 'next/link';
import { api, WorkspaceEntitlements } from '@/lib/api';
import Sidebar from '@/components/Sidebar';
import ChatWidget from '@/components/ChatWidget';
import { useLanguage } from '@/lib/i18n';
import { createWorkspaceStompClient, StompClientHandle } from '@/lib/socket';
import * as XLSX from 'xlsx';
import { 
  ArrowLeft, ChevronRight, Plus, Folder, FolderOpen, Users, Trash, PlusCircle, 
  Pencil, Shield, Activity, Layers,
  AlertTriangle
} from 'lucide-react';
import {
  Project,
  WorkspaceMember,
  CustomRole,
  DocFolderItem,
  DocFileItem,
  DeletionRequestItem,
  ALL_PERMISSIONS,
} from '@/components/workspace/types';
import WorkspaceModals from '@/components/workspace/WorkspaceModals';
import WorkspaceDocumentExplorer from '@/components/workspace/WorkspaceDocumentExplorer';
import UpgradeModal from '@/components/UpgradeModal';

export default function WorkspaceDetailPage() {
  const router = useRouter();
  const { workspaceId } = useParams() as { workspaceId: string };
  const { t, language } = useLanguage();

  const [projects, setProjects] = useState<Project[]>([]);
  const [members, setMembers] = useState<WorkspaceMember[]>([]);
  const [workspaceName, setWorkspaceName] = useState<string>('');
  const [loading, setLoading] = useState(true);

  // New Project Modal State
  const [showProjModal, setShowProjModal] = useState(false);
  const [newProjName, setNewProjName] = useState('');
  const [newProjDesc, setNewProjDesc] = useState('');
  const [projLoading, setProjLoading] = useState(false);
  const [projError, setProjError] = useState('');

  // Edit Project Modal State
  const [showEditProjModal, setShowEditProjModal] = useState(false);
  const [editingProjId, setEditingProjId] = useState('');
  const [editProjName, setEditProjName] = useState('');
  const [editProjDesc, setEditProjDesc] = useState('');
  const [editProjStatus, setEditProjStatus] = useState('ACTIVE');
  const [editProjLoading, setEditProjLoading] = useState(false);
  const [editProjError, setEditProjError] = useState('');

  // Add Member State
  const [showInviteModal, setShowInviteModal] = useState(false);
  const [centerToast, setCenterToast] = useState<{ title: string; message: string } | null>(null);
  const [memberEmail, setMemberEmail] = useState('');
  const [memberRole, setMemberRole] = useState('MEMBER');
  const [inviteTargetType, setInviteTargetType] = useState<'WORKSPACE' | 'PROJECT'>('WORKSPACE');
  const [inviteProjectId, setInviteProjectId] = useState('');
  const [memberLoading, setMemberLoading] = useState(false);
  const [memberError, setMemberError] = useState('');

  // Excel Batch Invite state
  const [inviteMode, setInviteMode] = useState<'SINGLE' | 'EXCEL'>('SINGLE');
  const [excelEmails, setExcelEmails] = useState<string[]>([]);
  const [excelFileName, setExcelFileName] = useState<string>('');
  const excelFileInputRef = useRef<HTMLInputElement | null>(null);

  const [pageError, setPageError] = useState('');

  // Workspace Document Explorer states
  const [workspaceActiveTab, setWorkspaceActiveTab] = useState<'projects' | 'documents'>('projects');
  const [docCurrentPath, setDocCurrentPath] = useState<Array<{ id: string; name: string; type: string; projectId?: string }>>([
    { id: 'root', name: 'Kho tài liệu', type: 'root' }
  ]);
  const [docFolders, setDocFolders] = useState<DocFolderItem[]>([]);
  const [docFiles, setDocFiles] = useState<DocFileItem[]>([]);
  const [isLoadingDocs, setIsLoadingDocs] = useState(false);
  const [showCreateDocFolderModal, setShowCreateDocFolderModal] = useState(false);
  const [newDocFolderName, setNewDocFolderName] = useState('');
  const [isUploadingDoc, setIsUploadingDoc] = useState(false);

  // Custom Roles & Permissions state
  const [customRoles, setCustomRoles] = useState<CustomRole[]>([]);
  const [showRoleMgrModal, setShowRoleMgrModal] = useState(false);
  const [selectedRole, setSelectedRole] = useState<CustomRole | null>(null);
  const [roleFormName, setRoleFormName] = useState('');
  const [roleFormDesc, setRoleFormDesc] = useState('');
  const [roleFormPermissions, setRoleFormPermissions] = useState<string[]>([]);
  const [roleFormLoading, setRoleFormLoading] = useState(false);
  const [roleFormError, setRoleFormError] = useState('');

  // Member overrides state
  const [showOverrideModal, setShowOverrideModal] = useState(false);
  const [overrideUser, setOverrideUser] = useState<WorkspaceMember | null>(null);
  const [overridePermissions, setOverridePermissions] = useState<Array<{ permission: string; allowed: boolean; inherited?: boolean }>>([]);
  const [overrideLoading, setOverrideLoading] = useState(false);
  const [myOverrides, setMyOverrides] = useState<Array<{ permission: string; allowed: boolean }>>([]);
  const [entitlements, setEntitlements] = useState<WorkspaceEntitlements | null>(null);
  const [upgradeModal, setUpgradeModal] = useState<{
    isOpen: boolean;
    requiredPlan: 'PRO' | 'ENTERPRISE';
    featureTitle?: string;
    description?: string;
  }>({ isOpen: false, requiredPlan: 'ENTERPRISE' });
  
  // Deletion Request Modal state
  const [showDeletionRequestModal, setShowDeletionRequestModal] = useState(false);
  const [deletionRequestProjectId, setDeletionRequestProjectId] = useState<string | null>(null);
  const [deletionRequestReason, setDeletionRequestReason] = useState('');
  const [deletionRequestLoading, setDeletionRequestLoading] = useState(false);

  // Approvals Modal state
  const [showApprovalsModal, setShowApprovalsModal] = useState(false);
  const [pendingRequests, setPendingRequests] = useState<DeletionRequestItem[]>([]);
  const [approvalsLoading, setApprovalsLoading] = useState(false);
  
  // Custom dialog modal states
  const [dialogConfig, setDialogConfig] = useState<{
    show: boolean;
    title: string;
    message: string;
    type: 'alert' | 'confirm';
    onConfirm?: () => void;
    onCancel?: () => void;
  } | null>(null);

  const showCustomConfirm = (message: string, onConfirm: () => void) => {
    setDialogConfig({
      show: true,
      title: 'Xác nhận',
      message,
      type: 'confirm',
      onConfirm: () => {
        onConfirm();
        setDialogConfig(null);
      },
      onCancel: () => setDialogConfig(null),
    });
  };

  const showCustomAlert = (message: string) => {
    setDialogConfig({
      show: true,
      title: 'Thông báo',
      message,
      type: 'alert',
      onConfirm: () => setDialogConfig(null),
    });
  };

  const stompClientRef = useRef<StompClientHandle | null>(null);

  const handleSocketMessage = (msg: { action?: string; payload?: WorkspaceMember }) => {
    const { action, payload } = msg;
    if (!payload) return;
    if (action === 'ADD_MEMBER') {
      setMembers((prev) => {
        if (prev.some((m) => m.userId === payload.userId)) return prev;
        return [...prev, payload];
      });
    } else if (action === 'REMOVE_MEMBER') {
      setMembers((prev) => prev.filter((m) => m.userId !== payload.userId));
    } else if (action === 'UPDATE_MEMBER') {
      setMembers((prev) =>
        prev.map((m) =>
          m.userId === payload.userId
            ? {
                ...m,
                role: payload.role,
                roleId: payload.roleId,
                customRoleName: payload.customRoleName,
              }
            : m
        )
      );
    }
  };

  const loadData = useCallback(async () => {
    try {
      setLoading(true);
      setPageError('');
      const myId = typeof window !== 'undefined' ? localStorage.getItem('userId') || '' : '';
      const [wsList, projData, memberData, rolesData, myPermOverrides, wsEntitlements] = await Promise.all([
        api.workspaces.list().catch(() => []),
        api.projects.list(workspaceId),
        api.workspaces.getMembers(workspaceId),
        api.workspaces.getRoles(workspaceId).catch(() => []),
        myId ? api.workspaces.getMemberPermissions(workspaceId, myId).catch(() => []) : Promise.resolve([]),
        api.workspaces.getEntitlements(workspaceId).catch(() => null),
      ]);
      setProjects(projData || []);
      setMembers(memberData || []);
      setCustomRoles(rolesData || []);
      setMyOverrides((myPermOverrides as Array<{ permission: string; allowed: boolean }>) || []);
      if (wsEntitlements) {
        setEntitlements(wsEntitlements);
      }

      const currentWs = (wsList || []).find((w: { id: string; name: string }) => w.id === workspaceId);
      if (currentWs) {
        setWorkspaceName(currentWs.name);
      }
    } catch (err: unknown) {
      console.error(err);
      setPageError(err instanceof Error ? err.message : 'Bạn không có quyền truy cập Workspace này hoặc đã rời khỏi Workspace.');
    } finally {
      setLoading(false);
    }
  }, [workspaceId]);

  useEffect(() => {
    const token = localStorage.getItem('token');
    if (!token) {
      router.push('/login');
      return;
    }
    loadData();
    if (workspaceId) {
      const client = createWorkspaceStompClient(workspaceId, handleSocketMessage);
      stompClientRef.current = client;
      return () => {
        if (client) client.deactivate();
      };
    }
  }, [workspaceId, router, loadData]);

  const fetchWorkspaceDocuments = useCallback(async () => {
    const currentView = docCurrentPath[docCurrentPath.length - 1];
    setIsLoadingDocs(true);
    try {
      if (currentView.id === 'root') {
        setDocFolders([
          { id: 'workspace_sys', name: 'Tài liệu Workspace', type: 'system_workspace' },
          { id: 'project_sys', name: 'Tài liệu Dự án', type: 'system_project' },
          { id: 'unclassified_sys', name: 'Tài liệu khác (Không phân loại)', type: 'system_unclassified' }
        ]);
        setDocFiles([]);
      } else if (currentView.type === 'system_workspace' || currentView.type === 'workspace_folder') {
        const parentId = currentView.type === 'workspace_folder' ? currentView.id : null;
        const folders = await api.workspaces.getFolders(workspaceId, parentId);
        const files = await api.workspaces.getFiles(workspaceId, parentId);
        setDocFolders(folders.map((f: { id: string; name: string }) => ({ ...f, type: 'workspace_folder' })));
        setDocFiles(files);
      } else if (currentView.type === 'system_project') {
        const myProjectFolders = projects.map((p: Project) => ({
          id: p.id,
          name: `Dự án: ${p.name}`,
          type: 'project_root',
          projectId: p.id
        }));
        setDocFolders(myProjectFolders);
        setDocFiles([]);
      } else if (currentView.type === 'project_root' || currentView.type === 'project_folder') {
        const projectId = currentView.projectId || currentView.id;
        const folderId = currentView.type === 'project_folder' ? currentView.id : null;
        const folders = await api.projects.getFolders(projectId, folderId);
        const files = await api.projects.getFiles(projectId, folderId);
        setDocFolders(folders.map((f: { id: string; name: string }) => ({ ...f, type: 'project_folder', projectId })));
        setDocFiles(files);
      } else if (currentView.type === 'system_unclassified') {
        const allDocs = await api.workspaces.getAllAccessibleDocuments(workspaceId);
        const taskFilesOnly = allDocs.filter((d: DocFileItem) => d.source && d.source.includes('Công việc'));
        setDocFolders([]);
        setDocFiles(taskFilesOnly);
      }
    } catch (err) {
      console.error('Failed to load workspace documents:', err);
    } finally {
      setIsLoadingDocs(false);
    }
  }, [docCurrentPath, workspaceId, projects]);

  useEffect(() => {
    if (workspaceActiveTab === 'documents') {
      fetchWorkspaceDocuments();
    }
  }, [docCurrentPath, workspaceActiveTab, fetchWorkspaceDocuments]);

  const handleOpenFolder = (folder: DocFolderItem) => {
    setDocCurrentPath((prev) => [
      ...prev,
      { id: folder.id, name: folder.name, type: folder.type, projectId: folder.projectId }
    ]);
  };

  const handleNavigateBreadcrumb = (index: number) => {
    setDocCurrentPath((prev) => prev.slice(0, index + 1));
  };

  const handleCreateDocFolder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newDocFolderName.trim()) return;
    const currentView = docCurrentPath[docCurrentPath.length - 1];
    const parentId = currentView.type === 'workspace_folder' ? currentView.id : null;
    try {
      await api.workspaces.createFolder(workspaceId, {
        name: newDocFolderName.trim(),
        parentId
      });
      setNewDocFolderName('');
      setShowCreateDocFolderModal(false);
      fetchWorkspaceDocuments();
      showCustomAlert('Đã tạo thư mục thành công!');
    } catch (err: unknown) {
      showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi tạo thư mục');
    }
  };

  const handleUploadDocFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    
    setIsUploadingDoc(true);
    const currentView = docCurrentPath[docCurrentPath.length - 1];
    const folderId = currentView.type === 'workspace_folder' ? currentView.id : null;
    
    try {
      const formData = new FormData();
      formData.append('file', file);
      const uploadRes = await api.uploadFile(formData);
      
      await api.workspaces.addFile(workspaceId, {
        name: file.name,
        url: uploadRes.url,
        size: file.size,
        type: file.type || 'application/octet-stream',
        folderId
      });
      
      fetchWorkspaceDocuments();
      showCustomAlert('Tải lên tệp thành công!');
    } catch (err: unknown) {
      showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi tải lên tệp');
    } finally {
      setIsUploadingDoc(false);
      e.target.value = '';
    }
  };

  const handleDeleteDocFolder = (folderId: string) => {
    showCustomConfirm('Bạn có chắc chắn muốn xóa thư mục này và TOÀN BỘ nội dung đệ quy bên trong?', async () => {
      try {
        await api.workspaces.deleteFolder(workspaceId, folderId);
        fetchWorkspaceDocuments();
        showCustomAlert('Đã xóa thư mục thành công!');
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi xóa thư mục');
      }
    });
  };

  const handleDeleteDocFile = (fileId: string) => {
    showCustomConfirm('Bạn có chắc chắn muốn xóa tệp tin này khỏi kho lưu trữ?', async () => {
      try {
        await api.workspaces.deleteFile(workspaceId, fileId);
        fetchWorkspaceDocuments();
        showCustomAlert('Đã xóa tệp tin thành công!');
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi xóa tệp tin');
      }
    });
  };

  const handleCreateProject = async (e: React.FormEvent) => {
    e.preventDefault();
    setProjError('');
    setProjLoading(true);

    try {
      await api.projects.create({
        name: newProjName,
        description: newProjDesc,
        workspaceId,
      });
      setShowProjModal(false);
      setNewProjName('');
      setNewProjDesc('');
      loadData();
    } catch (err: unknown) {
      setProjError(err instanceof Error ? err.message : 'Lỗi khi tạo dự án.');
    } finally {
      setProjLoading(false);
    }
  };

  const handleOpenEditProject = (e: React.MouseEvent, proj: Project) => {
    e.preventDefault();
    e.stopPropagation();
    setEditingProjId(proj.id);
    setEditProjName(proj.name);
    setEditProjDesc(proj.description || '');
    setEditProjStatus(proj.status || 'ACTIVE');
    setEditProjError('');
    setShowEditProjModal(true);
  };

  const handleUpdateProject = async (e: React.FormEvent) => {
    e.preventDefault();
    setEditProjError('');
    setEditProjLoading(true);

    try {
      await api.projects.update(editingProjId, {
        name: editProjName,
        description: editProjDesc,
        status: editProjStatus,
        workspaceId,
      });
      setShowEditProjModal(false);
      loadData();
    } catch (err: unknown) {
      setEditProjError(err instanceof Error ? err.message : 'Lỗi khi cập nhật dự án.');
    } finally {
      setEditProjLoading(false);
    }
  };

  const handleDeleteProject = (e: React.MouseEvent, projectId: string) => {
    e.preventDefault();
    e.stopPropagation();
    const myId = typeof window !== 'undefined' ? localStorage.getItem('userId') || '' : '';
    const myWorkspaceMember = members.find((m) => m.userId === myId);
    const isWorkspaceAdmin = myWorkspaceMember?.role === 'ADMIN';

    if (isWorkspaceAdmin) {
      showCustomConfirm('Bạn có chắc chắn muốn xóa dự án này? Toàn bộ thẻ công việc sẽ bị xóa theo.', async () => {
        try {
          await api.projects.delete(projectId);
          loadData();
        } catch (err: unknown) {
          showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi xóa dự án.');
        }
      });
    } else {
      setDeletionRequestProjectId(projectId);
      setDeletionRequestReason('');
      setShowDeletionRequestModal(true);
    }
  };

  const handleSubmitDeletionRequest = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!deletionRequestProjectId || !deletionRequestReason.trim()) return;

    setDeletionRequestLoading(true);
    try {
      await api.projects.requestDeletion(deletionRequestProjectId, deletionRequestReason.trim());
      setShowDeletionRequestModal(false);
      setDeletionRequestProjectId(null);
      setDeletionRequestReason('');
      showCustomAlert('Đã gửi yêu cầu xóa dự án tới Admin Workspace để phê duyệt.');
      loadData();
    } catch (err: unknown) {
      showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi gửi yêu cầu xóa dự án.');
    } finally {
      setDeletionRequestLoading(false);
    }
  };

  const loadPendingRequests = useCallback(async () => {
    try {
      const data = await api.projects.getDeletionRequests(workspaceId);
      setPendingRequests(data || []);
    } catch (err) {
      console.error('Failed to load pending deletion requests:', err);
    }
  }, [workspaceId]);

  const handleApproveDeletion = async (requestId: string) => {
    showCustomConfirm('Bạn có chắc chắn muốn CHẤP THUẬN xóa dự án này? Thao tác này sẽ xóa vĩnh viễn dự án và không thể khôi phục.', async () => {
      setApprovalsLoading(true);
      try {
        await api.projects.approveDeletion(requestId);
        showCustomAlert('Đã phê duyệt và xóa dự án thành công.');
        await loadPendingRequests();
        loadData();
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi phê duyệt xóa dự án.');
      } finally {
        setApprovalsLoading(false);
      }
    });
  };

  const handleRejectDeletion = async (requestId: string) => {
    showCustomConfirm('Bạn có chắc chắn muốn TỪ CHỐI yêu cầu xóa dự án này?', async () => {
      setApprovalsLoading(true);
      try {
        await api.projects.rejectDeletion(requestId);
        showCustomAlert('Đã từ chối yêu cầu xóa dự án.');
        await loadPendingRequests();
        loadData();
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Lỗi khi từ chối yêu cầu.');
      } finally {
        setApprovalsLoading(false);
      }
    });
  };

  const handleDeleteWorkspace = () => {
    showCustomConfirm(
      language === 'vi'
        ? 'Bạn có chắc chắn muốn XÓA HOÀN TOÀN Không gian làm việc này? Toàn bộ dự án và tệp tin liên quan sẽ bị xóa vĩnh viễn.'
        : 'Are you sure you want to PERMANENTLY DELETE this Workspace? All projects and files will be deleted permanently.',
      async () => {
        try {
          await api.workspaces.delete(workspaceId);
          showCustomAlert(language === 'vi' ? 'Đã xóa không gian làm việc thành công.' : 'Workspace deleted successfully.');
          router.push('/');
        } catch (err: unknown) {
          showCustomAlert(err instanceof Error ? err.message : (language === 'vi' ? 'Không thể xóa không gian làm việc.' : 'Failed to delete workspace.'));
        }
      }
    );
  };

  const handleExcelUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setExcelFileName(file.name);

    const reader = new FileReader();
    reader.onload = (evt) => {
      try {
        const data = new Uint8Array(evt.target?.result as ArrayBuffer);
        const workbook = XLSX.read(data, { type: 'array' });

        const allExtractedEmails: string[] = [];

        // Scan all sheets in the workbook
        workbook.SheetNames.forEach((sheetName) => {
          const worksheet = workbook.Sheets[sheetName];
          // Read raw matrix rows to catch every single cell
          const rawRows: unknown[][] = XLSX.utils.sheet_to_json(worksheet, { header: 1, defval: '' });

          rawRows.forEach((row) => {
            if (Array.isArray(row)) {
              row.forEach((cell) => {
                if (cell) {
                  const cellStr = String(cell);
                  const matches = cellStr.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/g);
                  if (matches) {
                    allExtractedEmails.push(...matches.map((m: string) => m.trim().toLowerCase()));
                  }
                }
              });
            }
          });
        });

        // Deduplicate emails
        const uniqueEmails = Array.from(new Set(allExtractedEmails));

        if (uniqueEmails.length === 0) {
          setMemberError('Không tìm thấy địa chỉ email hợp lệ trong file Excel vừa tải lên.');
          setExcelEmails([]);
        } else {
          setExcelEmails(uniqueEmails);
          setMemberError('');
        }
      } catch (err: unknown) {
        setMemberError('Lỗi đọc file Excel: ' + (err instanceof Error ? err.message : ''));
      }
    };
    reader.readAsArrayBuffer(file);
  };

  const handleClearExcelFile = () => {
    setExcelFileName('');
    setExcelEmails([]);
    setMemberError('');
    if (excelFileInputRef.current) {
      excelFileInputRef.current.value = '';
    }
  };

  const downloadSampleEmailTemplate = () => {
    const sampleData = [
      { 'STT': 1, 'Họ và tên': 'Nguyễn Văn A', 'Email': 'nguyenvana@example.com', 'Ghi chú': 'Trưởng phòng Kinh doanh' },
      { 'STT': 2, 'Họ và tên': 'Trần Thị B', 'Email': 'tranthib@example.com', 'Ghi chú': 'Lập trình viên Senior' },
      { 'STT': 3, 'Họ và tên': 'Lê Văn C', 'Email': 'levanc@example.com', 'Ghi chú': 'Thiết kế UI/UX' },
    ];
    const worksheet = XLSX.utils.json_to_sheet(sampleData);
    const workbook = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(workbook, worksheet, 'DanhSachEmail');
    XLSX.writeFile(workbook, 'Mau_Danh_Sach_Email_Homix.xlsx');
  };

  const handleAddMember = async (e: React.FormEvent) => {
    e.preventDefault();
    setMemberError('');
    setMemberLoading(true);

    try {
      const targetId = inviteTargetType === 'PROJECT' ? inviteProjectId : workspaceId;
      if (inviteTargetType === 'PROJECT' && !targetId) {
        throw new Error('Vui lòng chọn dự án để mời');
      }

      if (inviteMode === 'EXCEL') {
        if (excelEmails.length === 0) {
          throw new Error('Vui lòng tải lên file Excel có chứa email hợp lệ');
        }

        await api.notifications.inviteBatch({
          emails: excelEmails,
          targetType: inviteTargetType,
          targetId: targetId,
          role: memberRole,
        });

        const count = excelEmails.length;
        setExcelEmails([]);
        setShowInviteModal(false);

        setCenterToast({
          title: 'Đã gửi lời mời hàng loạt thành công! 🎉',
          message: `Hệ thống đã gửi lời mời xác nhận tới ${count} địa chỉ email từ file Excel.`,
        });
        setTimeout(() => setCenterToast(null), 4000);
      } else {
        await api.notifications.invite({
          email: memberEmail,
          targetType: inviteTargetType,
          targetId: targetId,
          role: memberRole,
        });

        const invitedEmail = memberEmail;
        setMemberEmail('');
        setShowInviteModal(false);

        setCenterToast({
          title: 'Đã gửi lời mời thành công! 🎉',
          message: `Hệ thống đã gửi lời mời xác nhận tới email "${invitedEmail}". Người dùng sẽ nhận được thông báo để chấp nhận.`,
        });
        setTimeout(() => setCenterToast(null), 4000);
      }
    } catch (err: unknown) {
      setMemberError(err instanceof Error ? err.message : 'Gửi lời mời thất bại. Chỉ Admin mới có quyền thực hiện.');
    } finally {
      setMemberLoading(false);
    }
  };

  const handleRequestLeave = () => {
    showCustomConfirm('Bạn có chắc chắn muốn gửi yêu cầu rời khỏi Workspace này? Yêu cầu sẽ được gửi tới Admin để phê duyệt.', async () => {
      try {
        await api.notifications.requestLeave({ targetType: 'WORKSPACE', targetId: workspaceId });
        showCustomAlert('Yêu cầu rời Workspace đã được gửi thành công tới Admin. Vui lòng chờ phê duyệt.');
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Không thể gửi yêu cầu rời.');
      }
    });
  };

  const handleRemoveMember = (userId: string, fullname: string) => {
    showCustomConfirm(`Bạn có chắc muốn xóa "${fullname}" khỏi workspace này?`, async () => {
      try {
        await api.workspaces.removeMember(workspaceId, userId);
        loadData();
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Không thể xóa thành viên (chỉ Admin mới có quyền).');
      }
    });
  };

  const handleChangeMemberRoleWithCustom = async (userId: string, targetValue: string) => {
    const isCustomRole = !['ADMIN', 'MEMBER', 'VIEWER'].includes(targetValue);
    if (isCustomRole && entitlements && !entitlements.canUseCustomRbac) {
      setUpgradeModal({
        isOpen: true,
        requiredPlan: 'ENTERPRISE',
        featureTitle: language === 'vi' ? 'Gán vai trò tùy chỉnh (ENTERPRISE)' : 'Custom Role Assignment (ENTERPRISE)',
        description:
          language === 'vi'
            ? 'Tạo và gán vai trò tùy chỉnh (Custom RBAC) chỉ khả dụng cho gói ENTERPRISE. Các gói FREE/PRO vẫn dùng 3 vai trò mặc định: ADMIN, MEMBER, VIEWER.'
            : 'Custom RBAC roles are available on the ENTERPRISE plan.',
      });
      return;
    }
    try {
      const updateData = isCustomRole 
        ? { role: 'MEMBER', roleId: targetValue } 
        : { role: targetValue, roleId: null };
      await api.workspaces.updateMemberRole(workspaceId, userId, updateData);
      loadData();
    } catch (err: unknown) {
      const apiErr = err as Error & { code?: string };
      if (apiErr.code === 'PLAN_UPGRADE_REQUIRED') {
        setUpgradeModal({
          isOpen: true,
          requiredPlan: 'ENTERPRISE',
          featureTitle: language === 'vi' ? 'Phân quyền RBAC tùy chỉnh' : 'Custom RBAC Matrix',
          description: apiErr.message,
        });
        return;
      }
      showCustomAlert(err instanceof Error ? err.message : 'Không thể cập nhật vai trò thành viên.');
    }
  };

  const handleSelectRole = (role: CustomRole | null) => {
    setSelectedRole(role);
    if (role) {
      setRoleFormName(role.name);
      setRoleFormDesc(role.description || '');
      setRoleFormPermissions(role.permissions || []);
    } else {
      setRoleFormName('');
      setRoleFormDesc('');
      setRoleFormPermissions([]);
    }
    setRoleFormError('');
  };

  const handleSaveRole = async (e: React.FormEvent) => {
    e.preventDefault();
    if (entitlements && !entitlements.canUseCustomRbac) {
      setUpgradeModal({
        isOpen: true,
        requiredPlan: 'ENTERPRISE',
        featureTitle: language === 'vi' ? 'Phân quyền RBAC tùy chỉnh (ENTERPRISE)' : 'Custom RBAC Matrix (ENTERPRISE)',
        description:
          language === 'vi'
            ? 'Tạo/sửa vai trò tùy chỉnh và phân quyền chi tiết yêu cầu gói ENTERPRISE.'
            : 'Creating/editing custom RBAC roles requires the ENTERPRISE plan.',
      });
      return;
    }
    setRoleFormError('');
    setRoleFormLoading(true);
    try {
      const payload = {
        name: roleFormName,
        description: roleFormDesc,
        permissions: roleFormPermissions
      };
      if (selectedRole) {
        await api.workspaces.updateRole(workspaceId, selectedRole.id, payload);
      } else {
        await api.workspaces.createRole(workspaceId, payload);
      }
      loadData();
      handleSelectRole(null);
    } catch (err: unknown) {
      const apiErr = err as Error & { code?: string };
      if (apiErr.code === 'PLAN_UPGRADE_REQUIRED') {
        setUpgradeModal({
          isOpen: true,
          requiredPlan: 'ENTERPRISE',
          featureTitle: language === 'vi' ? 'Phân quyền RBAC tùy chỉnh' : 'Custom RBAC Matrix',
          description: apiErr.message,
        });
        return;
      }
      setRoleFormError(err instanceof Error ? err.message : 'Không thể lưu vai trò.');
    } finally {
      setRoleFormLoading(false);
    }
  };

  const handleDeleteRole = (roleId: string) => {
    if (entitlements && !entitlements.canUseCustomRbac) {
      setUpgradeModal({
        isOpen: true,
        requiredPlan: 'ENTERPRISE',
        featureTitle: language === 'vi' ? 'Phân quyền RBAC tùy chỉnh (ENTERPRISE)' : 'Custom RBAC Matrix (ENTERPRISE)',
      });
      return;
    }
    showCustomConfirm('Bạn có chắc muốn xóa vai trò này? Các thành viên thuộc vai trò này sẽ trở về vai trò mặc định.', async () => {
      try {
        await api.workspaces.deleteRole(workspaceId, roleId);
        loadData();
        handleSelectRole(null);
      } catch (err: unknown) {
        showCustomAlert(err instanceof Error ? err.message : 'Không thể xóa vai trò.');
      }
    });
  };

  const handleOpenOverrideModal = async (member: WorkspaceMember) => {
    setOverrideUser(member);
    setShowOverrideModal(true);
    setOverrideLoading(true);
    try {
      const existing = await api.workspaces.getMemberPermissions(workspaceId, member.userId);
      const mapped = ALL_PERMISSIONS.map(p => {
        const found = existing?.find((e: { permission: string; allowed: boolean }) => e.permission === p.key);
        return {
          permission: p.key,
          allowed: found ? found.allowed : false,
          inherited: !found
        };
      });
      setOverridePermissions(mapped);
    } catch (err: unknown) {
      console.error(err);
    } finally {
      setOverrideLoading(false);
    }
  };

  const handleSaveOverrides = async () => {
    if (!overrideUser) return;
    if (entitlements && !entitlements.canUseCustomRbac) {
      setUpgradeModal({
        isOpen: true,
        requiredPlan: 'ENTERPRISE',
        featureTitle: language === 'vi' ? 'Ghi đè quyền thành viên (ENTERPRISE)' : 'Member Permission Overrides (ENTERPRISE)',
      });
      return;
    }
    setOverrideLoading(true);
    try {
      const overridesToSave = overridePermissions
        .filter(p => !p.inherited)
        .map(p => ({
          permission: p.permission,
          allowed: p.allowed
        }));
      await api.workspaces.saveMemberPermissions(workspaceId, overrideUser.userId, overridesToSave);
      setShowOverrideModal(false);
      showCustomAlert(`Đã cập nhật quyền chi tiết cho thành viên ${overrideUser.fullname}.`);
      loadData();
    } catch (err: unknown) {
      const apiErr = err as Error & { code?: string };
      if (apiErr.code === 'PLAN_UPGRADE_REQUIRED') {
        setShowOverrideModal(false);
        setUpgradeModal({
          isOpen: true,
          requiredPlan: 'ENTERPRISE',
          featureTitle: language === 'vi' ? 'Ghi đè quyền thành viên' : 'Member Permission Overrides',
          description: apiErr.message,
        });
        return;
      }
      showCustomAlert(err instanceof Error ? err.message : 'Không thể lưu quyền chi tiết.');
    } finally {
      setOverrideLoading(false);
    }
  };

  const currentUserId = typeof window !== 'undefined' ? localStorage.getItem('userId') : null;
  const currentUserMember = members.find((m) => m.userId === currentUserId);
  const isAdmin = currentUserMember?.role === 'ADMIN';

  useEffect(() => {
    if (workspaceId && isAdmin) {
      loadPendingRequests();
    }
  }, [workspaceId, isAdmin, members, loadPendingRequests]);

  const checkPermission = (permKey: string): boolean => {
    // 1. Direct overrides take precedence
    const override = myOverrides.find((o) => o.permission === permKey);
    if (override !== undefined) {
      return override.allowed;
    }

    // 2. Look up member role
    if (!currentUserMember) return false;

    // 3. Workspace Admin bypass
    if (currentUserMember.role === 'ADMIN') return true;

    // 4. Custom role look up
    if (currentUserMember.roleId) {
      const customRole = customRoles.find((r) => r.id === currentUserMember.roleId);
      if (customRole) {
        return customRole.permissions?.includes(permKey) || false;
      }
    }

    // 5. Default roles fallback mapping
    if (currentUserMember.role === 'MEMBER') {
      const adminPermissions = [
        'WORKSPACE_UPDATE',
        'WORKSPACE_DELETE',
        'WORKSPACE_ROLE_MANAGE',
        'WORKSPACE_MEMBER_REMOVE',
        'WORKSPACE_MEMBER_INVITE',
        'PROJECT_DELETE'
      ];
      return !adminPermissions.includes(permKey);
    }

    if (currentUserMember.role === 'VIEWER') {
      const viewerPermissions = [
        'WORKSPACE_VIEW',
        'PROJECT_VIEW',
        'TASK_VIEW'
      ];
      return viewerPermissions.includes(permKey);
    }

    return false;
  };

  if (loading) {
    return (
      <div className="min-h-screen w-full flex items-center justify-center bg-background">
        <div className="animate-spin rounded-full h-10 w-10 border-t-2 border-b-2 border-primary"></div>
      </div>
    );
  }

  if (pageError) {
    return (
      <div className="flex h-screen w-full bg-background text-foreground relative font-sans items-center justify-center">
        <Sidebar />
        <div className="flex-1 text-center p-8 max-w-md mx-auto relative z-10">
          <div className="w-16 h-16 rounded-2xl bg-amber-500/10 text-amber-400 flex items-center justify-center mx-auto mb-4 border border-amber-500/20">
            <Shield className="w-8 h-8" />
          </div>
          <h2 className="text-xl font-bold font-display text-heading mb-2">Không có quyền truy cập</h2>
          <p className="text-secondary text-xs leading-relaxed mb-6">
            {pageError}
          </p>
          <Link href="/" className="ui-btn-primary px-5 py-2.5 text-xs font-bold inline-flex items-center gap-2">
            <ArrowLeft className="w-4 h-4" /> Quay lại Trang chủ
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="flex h-screen w-full bg-background text-foreground relative font-sans overflow-hidden">
      <div className="absolute top-0 left-0 w-[50%] h-[40%] rounded-full glow-orb-primary blur-[140px] pointer-events-none" />

      <Sidebar />

      <div className="flex-1 flex flex-col min-w-0 h-screen relative z-10 overflow-y-auto pb-12">
        {/* Top Breadcrumb Navigation */}
        <div className="max-w-6xl w-full mx-auto pl-16 pr-6 md:px-6 mt-5 flex items-center justify-between gap-4">
          <nav aria-label="Breadcrumb" className="flex items-center gap-2 text-xs font-semibold text-secondary min-w-0">
            <Link href="/" className="flex items-center gap-1.5 hover:text-primary transition-colors shrink-0">
              <ArrowLeft className="h-4 w-4" />
              <span>{language === 'vi' ? 'Tổng quan Workspace' : 'Workspace Hub'}</span>
            </Link>
            <ChevronRight className="h-3.5 w-3.5 text-muted shrink-0" />
            <span className="text-heading font-bold truncate">
              {workspaceName || t('workspaceDetailsTitle')}
            </span>
          </nav>

          {isAdmin && (
            <button
              onClick={handleDeleteWorkspace}
              className="px-3 py-1.5 text-[11px] font-bold flex items-center gap-1.5 rounded-xl bg-rose-500/10 text-rose-500 dark:text-rose-400 border border-rose-500/20 hover:bg-rose-500 hover:text-white transition-all cursor-pointer shrink-0"
              title={language === 'vi' ? 'Xóa hoàn toàn không gian làm việc (Chỉ Admin)' : 'Delete Workspace (Admin Only)'}
            >
              <Trash className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">{language === 'vi' ? 'Xóa Workspace' : 'Delete Workspace'}</span>
            </button>
          )}
        </div>

        {/* Hero Header Banner & Stats Overview */}
        <div className="max-w-6xl w-full mx-auto px-6 mt-4">
          <div className="glass p-5 md:p-6 rounded-2xl border border-border relative overflow-hidden shadow-lg">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 relative z-10">
              <div className="min-w-0">
                <div className="flex items-center gap-2 mb-1.5">
                  <span className="text-[10px] font-bold text-primary bg-primary/10 border border-primary/20 px-2.5 py-0.5 rounded-full uppercase tracking-wider">
                    Homix Workspace
                  </span>
                  <span className="text-[10px] font-semibold text-emerald-500 dark:text-emerald-400 bg-emerald-500/10 border border-emerald-500/20 px-2.5 py-0.5 rounded-full flex items-center gap-1">
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" /> {t('activeStatus')}
                  </span>
                </div>
                <h1 className="text-xl md:text-2xl font-black font-display text-heading tracking-tight truncate">
                  {workspaceName || t('workspaceDetailsTitle')}
                </h1>
                <p className="text-secondary text-xs mt-0.5 max-w-xl leading-relaxed">
                  {t('workspaceDetailsDesc')}
                </p>
              </div>

              {/* Primary Action Buttons */}
              <div className="flex flex-wrap items-center gap-2.5 shrink-0">
                {checkPermission('WORKSPACE_MEMBER_INVITE') && (
                  <button
                    onClick={() => setShowInviteModal(true)}
                    className="ui-btn-secondary px-4 py-2 text-xs font-bold flex items-center gap-2 border-primary/30 text-primary hover:bg-primary/10"
                  >
                    <Users className="h-4 w-4" />
                    {t('addMember')}
                  </button>
                )}
                {checkPermission('PROJECT_CREATE') && (
                  <button
                    onClick={() => setShowProjModal(true)}
                    className="ui-btn-primary px-4 py-2 text-xs font-bold flex items-center gap-2 shadow-md hover:scale-[1.02] transition-transform"
                  >
                    <Plus className="h-4 w-4" />
                    {t('createProject')}
                  </button>
                )}
              </div>
            </div>

            {/* 4 Stats Grid */}
            <div className="grid grid-cols-2 md:grid-cols-4 gap-3 mt-5 pt-5 border-t border-border-subtle">
              <div className="bg-surface/50 border border-border p-3.5 rounded-xl">
                <div className="flex items-center justify-between text-muted mb-1">
                  <span className="text-[10px] font-bold uppercase tracking-wider">{t('totalProjectsCount')}</span>
                  <Layers className="h-4 w-4 text-primary" />
                </div>
                <div className="text-lg font-extrabold text-heading">{projects.length}</div>
                <div className="text-[10px] text-secondary mt-0.5">
                  {projects.filter(p => p.status === 'COMPLETED').length} {t('completedCount')}
                </div>
              </div>

              <div className="bg-surface/50 border border-border p-3.5 rounded-xl">
                <div className="flex items-center justify-between text-muted mb-1">
                  <span className="text-[10px] font-bold uppercase tracking-wider">{t('membersCount')}</span>
                  <Users className="h-4 w-4 text-blue-400" />
                </div>
                <div className="text-lg font-extrabold text-heading">{members.length}</div>
                <div className="text-[10px] text-secondary mt-0.5">
                  {members.filter(m => m.role === 'ADMIN').length} {t('adminCount')}
                </div>
              </div>

              <div className="bg-surface/50 border border-border p-3.5 rounded-xl">
                <div className="flex items-center justify-between text-muted mb-1">
                  <span className="text-[10px] font-bold uppercase tracking-wider">{t('activityLevel')}</span>
                  <Activity className="h-4 w-4 text-emerald-400" />
                </div>
                <div className="text-lg font-extrabold text-emerald-500 dark:text-emerald-400">{t('stableStatus')}</div>
                <div className="text-[10px] text-secondary mt-0.5">{t('syncedWebSocket')}</div>
              </div>

              <div className="bg-surface/50 border border-border p-3.5 rounded-xl">
                <div className="flex items-center justify-between text-muted mb-1">
                  <span className="text-[10px] font-bold uppercase tracking-wider">{t('yourRole')}</span>
                  <Shield className="h-4 w-4 text-amber-400" />
                </div>
                <div className="text-lg font-extrabold text-heading">
                  {isAdmin ? 'ADMIN' : (currentUserMember?.role || 'MEMBER')}
                </div>
                <div className="text-[10px] text-secondary mt-0.5">{t('systemPermission')}</div>
              </div>
            </div>
          </div>
        </div>

        <main className="max-w-6xl mx-auto px-6 mt-6 grid grid-cols-1 lg:grid-cols-3 gap-8 relative z-10 w-full">
          {/* Left Column: Projects list */}
          <div className="lg:col-span-2 space-y-5">
            {/* Tabs for Workspace Left Column */}
            <div className="flex items-center justify-between border-b border-border-subtle/80 gap-4">
              <div className="flex items-center gap-6">
                <button
                  type="button"
                  onClick={() => setWorkspaceActiveTab('projects')}
                  className={`pb-3 text-sm font-extrabold border-b-2 transition-all flex items-center gap-2 border-0 bg-transparent cursor-pointer ${
                    workspaceActiveTab === 'projects'
                      ? 'border-primary text-primary'
                      : 'border-transparent text-secondary hover:text-foreground'
                  }`}
                >
                  <Folder className="h-4 w-4" />
                  <span>{language === 'vi' ? 'Dự án' : 'Projects'} ({projects.length})</span>
                </button>
                <button
                  type="button"
                  onClick={() => setWorkspaceActiveTab('documents')}
                  className={`pb-3 text-sm font-extrabold border-b-2 transition-all flex items-center gap-2 border-0 bg-transparent cursor-pointer ${
                    workspaceActiveTab === 'documents'
                      ? 'border-primary text-primary'
                      : 'border-transparent text-secondary hover:text-foreground'
                  }`}
                >
                  <FolderOpen className="h-4 w-4" />
                  <span>{language === 'vi' ? 'Kho tài liệu & Thư mục' : 'Documents & Folders'}</span>
                </button>
              </div>

              {workspaceActiveTab === 'projects' && checkPermission('PROJECT_CREATE') && (
                <button
                  onClick={() => setShowProjModal(true)}
                  className="pb-2.5 text-xs font-bold text-primary flex items-center gap-1 hover:underline border-0 bg-transparent cursor-pointer shrink-0"
                >
                  <Plus className="h-3.5 w-3.5" />
                  {t('create')}
                </button>
              )}
            </div>

            {workspaceActiveTab === 'projects' ? (
              <>
                {projects.length === 0 ? (
                  <div className="glass rounded-2xl p-12 text-center border border-border">
                    <Folder className="h-12 w-12 text-muted mx-auto mb-4" />
                    <h3 className="text-lg font-semibold mb-2 text-heading">{t('noProjectYetTitle')}</h3>
                    <p className="text-secondary text-sm mb-6">
                      {t('noProjectYetDesc')}
                    </p>
                    {checkPermission('PROJECT_CREATE') && (
                      <button onClick={() => setShowProjModal(true)} className="ui-btn-primary px-5 py-2.5 text-sm border-0 cursor-pointer rounded-xl">
                        {t('createNewProjectBtn')}
                      </button>
                    )}
                  </div>
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    {projects.map((proj) => (
                      <Link key={proj.id} href={`/project/${proj.id}`}>
                        <div className="glass hover:border-primary/50 p-5 rounded-2xl transition-all cursor-pointer group hover:scale-[1.01] flex flex-col justify-between min-h-[170px] relative border border-border shadow-sm hover:shadow-md">
                          <div>
                            <div className="flex items-start justify-between gap-2">
                              <h3 className="font-bold text-sm group-hover:text-primary transition-colors text-title">
                                {proj.name}
                              </h3>
                              <span className={`text-[10px] font-bold px-2.5 py-0.5 rounded-full border shrink-0 ${
                                proj.status === 'COMPLETED' ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20' :
                                proj.status === 'ARCHIVED' ? 'bg-zinc-800 text-zinc-400 border-zinc-700' :
                                proj.status === 'DELETION_PENDING' ? 'bg-rose-500/10 text-rose-400 border-rose-500/20 animate-pulse' :
                                'bg-primary/10 text-primary border-primary/20'
                              }`}>
                                {proj.status === 'COMPLETED' ? t('done') :
                                 proj.status === 'ARCHIVED' ? 'Archived' :
                                 proj.status === 'DELETION_PENDING' ? 'Chờ duyệt xóa ⚠️' :
                                 t('inProgress')}
                              </span>
                            </div>
                            <p className="text-secondary text-xs mt-2 line-clamp-2 leading-relaxed">
                              {proj.description || 'Không có mô tả chi tiết.'}
                            </p>
                          </div>

                          <div className="flex items-center justify-between text-[11px] text-muted mt-4 pt-3 border-t border-border-subtle">
                            <span>Tạo ngày: {new Date(proj.createdAt).toLocaleDateString('vi-VN')}</span>
                            <div className="flex items-center gap-1.5">
                              {checkPermission('PROJECT_UPDATE') && proj.status !== 'DELETION_PENDING' && (
                                <button
                                  type="button"
                                  onClick={(e) => { e.preventDefault(); e.stopPropagation(); handleOpenEditProject(e, proj); }}
                                  className="p-1.5 rounded-lg text-secondary hover:text-primary hover:bg-primary/10 transition-colors border-0 bg-transparent cursor-pointer"
                                  title="Sửa thông tin dự án"
                                >
                                  <Pencil className="h-3.5 w-3.5" />
                                </button>
                              )}
                              {checkPermission('PROJECT_DELETE') && proj.status !== 'DELETION_PENDING' && (
                                <button
                                  type="button"
                                  onClick={(e) => { e.preventDefault(); e.stopPropagation(); handleDeleteProject(e, proj.id); }}
                                  className="p-1.5 rounded-lg text-muted hover:text-error hover:bg-error-muted transition-colors border-0 bg-transparent cursor-pointer"
                                  title="Xóa dự án"
                                >
                                  <Trash className="h-3.5 w-3.5" />
                                </button>
                              )}
                            </div>
                          </div>
                        </div>
                      </Link>
                    ))}
                  </div>
                )}
              </>
            ) : (
              <WorkspaceDocumentExplorer
                docCurrentPath={docCurrentPath}
                docFolders={docFolders}
                docFiles={docFiles}
                isLoadingDocs={isLoadingDocs}
                isUploadingDoc={isUploadingDoc}
                showCreateDocFolderModal={showCreateDocFolderModal}
                newDocFolderName={newDocFolderName}
                canUpload={currentUserMember?.role !== 'VIEWER'}
                canDelete={isAdmin}
                currentUserId={currentUserId}
                setShowCreateDocFolderModal={setShowCreateDocFolderModal}
                setNewDocFolderName={setNewDocFolderName}
                handleNavigateBreadcrumb={handleNavigateBreadcrumb}
                handleUploadDocFile={handleUploadDocFile}
                handleOpenFolder={handleOpenFolder}
                handleDeleteDocFolder={handleDeleteDocFolder}
                handleDeleteDocFile={handleDeleteDocFile}
                handleCreateDocFolder={handleCreateDocFolder}
              />
            )}
          </div>

          {/* Right Column: Member Management */}
          <div className="space-y-6">
            {isAdmin && pendingRequests.length > 0 && (
              <div className="glass p-6 rounded-2xl border-rose-500/20 bg-rose-500/5 relative overflow-hidden group shadow-lg">
                <div className="absolute top-0 right-0 w-24 h-24 bg-rose-500/10 rounded-full blur-2xl -mr-8 -mt-8 transition-transform group-hover:scale-125 duration-700" />
                <div className="relative z-10 flex items-start gap-4">
                  <div className="p-3 rounded-2xl bg-rose-500/10 text-rose-400 border border-rose-500/20 shrink-0">
                    <AlertTriangle className="h-5 w-5 animate-bounce" />
                  </div>
                  <div className="flex-1 min-w-0">
                    <h3 className="text-sm font-extrabold text-rose-200 tracking-wide font-display">
                      Yêu cầu phê duyệt ({pendingRequests.length})
                    </h3>
                    <p className="text-[11px] text-rose-300/80 mt-1 leading-relaxed">
                      Có {pendingRequests.length} dự án đang yêu cầu phê duyệt xóa từ Admin Dự án.
                    </p>
                    <button
                      type="button"
                      onClick={() => setShowApprovalsModal(true)}
                      className="mt-3.5 px-4 py-2 w-full text-xs font-bold bg-rose-600 hover:bg-rose-700 text-white rounded-xl transition-all shadow-md shadow-rose-900/30 flex items-center justify-center gap-1.5 border-0 cursor-pointer"
                    >
                      Xem danh sách chờ duyệt
                    </button>
                  </div>
                </div>
              </div>
            )}

            <div className="glass p-6 rounded-2xl border border-border">
              <div className="flex items-center justify-between mb-4">
                <h3 className="text-base font-bold font-display flex items-center gap-2 text-heading">
                  <Users className="h-5 w-5 text-primary" />
                  {t('membersCount')} ({members.length})
                </h3>
                <button
                  type="button"
                  onClick={handleRequestLeave}
                  className="text-[11px] font-bold text-rose-700 dark:text-rose-400 bg-rose-50 dark:bg-rose-500/10 hover:bg-rose-100 dark:hover:bg-rose-500/20 border border-rose-200 dark:border-rose-500/30 px-2.5 py-1 rounded-lg transition-all shadow-sm"
                  title="Gửi yêu cầu rời Workspace tới Admin"
                >
                  {language === 'vi' ? 'Yêu cầu rời' : 'Request Leave'}
                </button>
              </div>

              {/* Only members with WORKSPACE_MEMBER_INVITE permission can see the Invite Member button */}
              {checkPermission('WORKSPACE_MEMBER_INVITE') ? (
                <button
                  type="button"
                  onClick={() => {
                    setMemberError('');
                    setShowInviteModal(true);
                  }}
                  className="ui-btn-primary w-full py-3 flex items-center justify-center gap-2 text-xs font-bold tracking-wider mb-6 shadow-md hover:scale-[1.01] transition-transform"
                >
                  <PlusCircle className="h-4 w-4" />
                  {t('inviteMemberModalTitle')}
                </button>
              ) : (
                <div className="p-3.5 rounded-xl bg-surface border border-border text-xs text-secondary text-center mb-6">
                  {language === 'vi' ? '🔒 Bạn không có quyền mời thành viên mới.' : '🔒 You do not have permission to invite new members.'}
                </div>
              )}

              {/* Members List */}
              <div className="border-t border-border-subtle pt-4 space-y-3">
                <div className="flex items-center justify-between mb-3">
                  <h4 className="text-xs font-bold text-heading uppercase tracking-wider">
                    {language === 'vi' ? 'Danh sách thành viên hiện tại' : 'Current Members List'}
                  </h4>
                  {checkPermission('WORKSPACE_ROLE_MANAGE') && (
                    <button
                      onClick={() => {
                        if (entitlements && !entitlements.canUseCustomRbac) {
                          setUpgradeModal({
                            isOpen: true,
                            requiredPlan: 'ENTERPRISE',
                            featureTitle: language === 'vi' ? 'Phân quyền RBAC tùy chỉnh (ENTERPRISE)' : 'Custom RBAC Matrix (ENTERPRISE)',
                            description:
                              language === 'vi'
                                ? 'Gói hiện tại hỗ trợ đầy đủ 3 vai trò mặc định (ADMIN, MEMBER, VIEWER). Nâng cấp ENTERPRISE để tạo vai trò tùy chỉnh và ghi đè từng quyền.'
                                : 'Upgrade to ENTERPRISE to create custom RBAC roles and member permission overrides.',
                          });
                          return;
                        }
                        setShowRoleMgrModal(true);
                      }}
                      className="text-[10px] font-bold text-primary hover:underline flex items-center gap-1 cursor-pointer bg-transparent border-0"
                    >
                      <Layers className="h-3 w-3" />
                      {language === 'vi' ? 'Quản lý vai trò' : 'Manage Roles'}
                      {entitlements && !entitlements.canUseCustomRbac && (
                        <span className="ml-1 px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-400 text-[8px] font-black">
                          ENT
                        </span>
                      )}
                    </button>
                  )}
                </div>

                <div className="space-y-2.5 max-h-72 overflow-y-auto no-scrollbar">
                  {members.map((m) => (
                    <div
                      key={m.userId}
                      className="flex items-center justify-between p-3 rounded-xl bg-surface border border-border text-xs gap-2"
                    >
                      <div className="flex items-center gap-2.5 min-w-0 flex-1">
                        <div className="w-8 h-8 rounded-full bg-primary/10 border border-primary/20 flex items-center justify-center font-bold text-primary text-xs shrink-0">
                          {m.fullname ? m.fullname.charAt(0).toUpperCase() : 'U'}
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="font-bold text-heading truncate">{m.fullname}</div>
                          <div className="text-[10px] text-muted truncate">{m.email}</div>
                        </div>
                      </div>

                      <div className="flex items-center gap-1.5 shrink-0">
                        {checkPermission('WORKSPACE_ROLE_MANAGE') ? (
                          <select
                            value={m.roleId || m.role}
                            onChange={(e) => handleChangeMemberRoleWithCustom(m.userId, e.target.value)}
                            className="bg-surface border border-border text-[10px] font-bold text-primary rounded-lg px-2 py-1 focus:outline-none cursor-pointer"
                          >
                            <optgroup label="Hệ thống (Default)">
                              <option value="ADMIN">ADMIN</option>
                              <option value="MEMBER">MEMBER</option>
                              <option value="VIEWER">VIEWER</option>
                            </optgroup>
                            {customRoles.length > 0 && (
                              <optgroup label="Tùy chỉnh (Custom Roles)">
                                {customRoles.map((cr) => (
                                  <option key={cr.id} value={cr.id}>{cr.name}</option>
                                ))}
                              </optgroup>
                            )}
                          </select>
                        ) : (
                          <span className="text-[10px] font-bold text-secondary uppercase bg-surface-elevated border border-border px-2.5 py-1 rounded-lg">
                            {(() => {
                              if (m.roleId) {
                                const cr = customRoles.find((r) => r.id === m.roleId);
                                if (cr) return cr.name;
                              }
                              return m.role;
                            })()}
                          </span>
                        )}
                        
                        {checkPermission('WORKSPACE_ROLE_MANAGE') && (
                          <button
                            onClick={() => handleOpenOverrideModal(m)}
                            className="p-1 rounded text-muted hover:text-primary hover:bg-primary-muted transition-colors cursor-pointer border-0 bg-transparent"
                            title="Cấu hình quyền chi tiết cho thành viên"
                          >
                            <Shield className="h-3.5 w-3.5" />
                          </button>
                        )}
                        
                        {checkPermission('WORKSPACE_MEMBER_REMOVE') && (
                          <button
                            onClick={() => handleRemoveMember(m.userId, m.fullname)}
                            className="p-1 rounded text-muted hover:text-error hover:bg-error-muted transition-colors cursor-pointer border-0 bg-transparent"
                            title="Xóa thành viên khỏi workspace"
                          >
                            <Trash className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        </main>

        <WorkspaceModals
          t={t}
          language={language}
          projects={projects}
          members={members}
          showProjModal={showProjModal}
          setShowProjModal={setShowProjModal}
          projError={projError}
          projLoading={projLoading}
          newProjName={newProjName}
          setNewProjName={setNewProjName}
          newProjDesc={newProjDesc}
          setNewProjDesc={setNewProjDesc}
          handleCreateProject={handleCreateProject}
          showDeletionRequestModal={showDeletionRequestModal}
          setShowDeletionRequestModal={setShowDeletionRequestModal}
          setDeletionRequestProjectId={setDeletionRequestProjectId}
          deletionRequestReason={deletionRequestReason}
          setDeletionRequestReason={setDeletionRequestReason}
          deletionRequestLoading={deletionRequestLoading}
          handleSubmitDeletionRequest={handleSubmitDeletionRequest}
          showEditProjModal={showEditProjModal}
          setShowEditProjModal={setShowEditProjModal}
          editProjError={editProjError}
          editProjLoading={editProjLoading}
          editProjName={editProjName}
          setEditProjName={setEditProjName}
          editProjDesc={editProjDesc}
          setEditProjDesc={setEditProjDesc}
          editProjStatus={editProjStatus}
          setEditProjStatus={setEditProjStatus}
          handleUpdateProject={handleUpdateProject}
          centerToast={centerToast}
          setCenterToast={setCenterToast}
          showInviteModal={showInviteModal}
          setShowInviteModal={setShowInviteModal}
          memberError={memberError}
          memberLoading={memberLoading}
          inviteMode={inviteMode}
          setInviteMode={setInviteMode}
          inviteTargetType={inviteTargetType}
          setInviteTargetType={setInviteTargetType}
          inviteProjectId={inviteProjectId}
          setInviteProjectId={setInviteProjectId}
          memberEmail={memberEmail}
          setMemberEmail={setMemberEmail}
          memberRole={memberRole}
          setMemberRole={setMemberRole}
          excelFileName={excelFileName}
          excelEmails={excelEmails}
          excelFileInputRef={excelFileInputRef}
          downloadSampleEmailTemplate={downloadSampleEmailTemplate}
          handleExcelUpload={handleExcelUpload}
          handleClearExcelFile={handleClearExcelFile}
          handleAddMember={handleAddMember}
          dialogConfig={dialogConfig}
          showRoleMgrModal={showRoleMgrModal}
          setShowRoleMgrModal={setShowRoleMgrModal}
          customRoles={customRoles}
          selectedRole={selectedRole}
          handleSelectRole={handleSelectRole}
          handleDeleteRole={handleDeleteRole}
          roleFormError={roleFormError}
          roleFormName={roleFormName}
          setRoleFormName={setRoleFormName}
          roleFormDesc={roleFormDesc}
          setRoleFormDesc={setRoleFormDesc}
          roleFormPermissions={roleFormPermissions}
          setRoleFormPermissions={setRoleFormPermissions}
          roleFormLoading={roleFormLoading}
          handleSaveRole={handleSaveRole}
          showOverrideModal={showOverrideModal}
          setShowOverrideModal={setShowOverrideModal}
          overrideUser={overrideUser}
          setOverrideUser={setOverrideUser}
          overrideLoading={overrideLoading}
          overridePermissions={overridePermissions}
          setOverridePermissions={setOverridePermissions}
          handleSaveOverrides={handleSaveOverrides}
          showApprovalsModal={showApprovalsModal}
          setShowApprovalsModal={setShowApprovalsModal}
          pendingRequests={pendingRequests}
          approvalsLoading={approvalsLoading}
          handleRejectDeletion={handleRejectDeletion}
          handleApproveDeletion={handleApproveDeletion}
        />

        <UpgradeModal
          isOpen={upgradeModal.isOpen}
          onClose={() => setUpgradeModal((prev) => ({ ...prev, isOpen: false }))}
          requiredPlan={upgradeModal.requiredPlan}
          featureTitle={upgradeModal.featureTitle}
          description={upgradeModal.description}
        />

      {workspaceId && workspaceName && (
        <ChatWidget
          targetType="WORKSPACE"
          targetId={workspaceId}
          targetName={workspaceName}
          workspaceId={workspaceId}
          isViewer={currentUserMember?.role === 'VIEWER'}
        />
      )}
      </div>
    </div>
  );
}
