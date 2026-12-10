'use client';

import React from 'react';
import {
  Plus,
  Users,
  Trash,
  Shield,
  X,
  CheckCircle2,
  Layers,
  FileSpreadsheet,
  Download,
  Bell,
  AlertTriangle,
} from 'lucide-react';
import { useLanguage } from '@/lib/i18n';
import {
  Project,
  WorkspaceMember,
  CustomRole,
  DeletionRequestItem,
  ALL_PERMISSIONS,
} from './types';

interface WorkspaceModalsProps {
  t: ReturnType<typeof useLanguage>['t'];
  language: string;
  projects: Project[];
  members: WorkspaceMember[];

  // Create Project Modal
  showProjModal: boolean;
  setShowProjModal: (val: boolean) => void;
  projError: string;
  projLoading: boolean;
  newProjName: string;
  setNewProjName: (val: string) => void;
  newProjDesc: string;
  setNewProjDesc: (val: string) => void;
  handleCreateProject: (e: React.FormEvent) => void;

  // Deletion Request Modal
  showDeletionRequestModal: boolean;
  setShowDeletionRequestModal: (val: boolean) => void;
  setDeletionRequestProjectId: (val: string | null) => void;
  deletionRequestReason: string;
  setDeletionRequestReason: (val: string) => void;
  deletionRequestLoading: boolean;
  handleSubmitDeletionRequest: (e: React.FormEvent) => void;

  // Edit Project Modal
  showEditProjModal: boolean;
  setShowEditProjModal: (val: boolean) => void;
  editProjError: string;
  editProjLoading: boolean;
  editProjName: string;
  setEditProjName: (val: string) => void;
  editProjDesc: string;
  setEditProjDesc: (val: string) => void;
  editProjStatus: string;
  setEditProjStatus: (val: string) => void;
  handleUpdateProject: (e: React.FormEvent) => void;

  // Center Toast
  centerToast: { title: string; message: string } | null;
  setCenterToast: (val: { title: string; message: string } | null) => void;

  // Invite Member Modal
  showInviteModal: boolean;
  setShowInviteModal: (val: boolean) => void;
  memberError: string;
  memberLoading: boolean;
  inviteMode: 'SINGLE' | 'EXCEL';
  setInviteMode: (val: 'SINGLE' | 'EXCEL') => void;
  inviteTargetType: 'WORKSPACE' | 'PROJECT';
  setInviteTargetType: (val: 'WORKSPACE' | 'PROJECT') => void;
  inviteProjectId: string;
  setInviteProjectId: (val: string) => void;
  memberEmail: string;
  setMemberEmail: (val: string) => void;
  memberRole: string;
  setMemberRole: (val: string) => void;
  excelFileName: string;
  excelEmails: string[];
  excelFileInputRef: React.RefObject<HTMLInputElement | null>;
  downloadSampleEmailTemplate: () => void;
  handleExcelUpload: (e: React.ChangeEvent<HTMLInputElement>) => void;
  handleClearExcelFile: () => void;
  handleAddMember: (e: React.FormEvent) => void;

  // Custom Dialog Modal
  dialogConfig: {
    show: boolean;
    title: string;
    message: string;
    type: 'alert' | 'confirm';
    onConfirm?: () => void;
    onCancel?: () => void;
  } | null;

  // Custom Roles Management Modal
  showRoleMgrModal: boolean;
  setShowRoleMgrModal: (val: boolean) => void;
  customRoles: CustomRole[];
  selectedRole: CustomRole | null;
  handleSelectRole: (role: CustomRole | null) => void;
  handleDeleteRole: (roleId: string) => void;
  roleFormError: string;
  roleFormName: string;
  setRoleFormName: (val: string) => void;
  roleFormDesc: string;
  setRoleFormDesc: (val: string) => void;
  roleFormPermissions: string[];
  setRoleFormPermissions: React.Dispatch<React.SetStateAction<string[]>>;
  roleFormLoading: boolean;
  handleSaveRole: (e: React.FormEvent) => void;

  // Member Overrides Modal
  showOverrideModal: boolean;
  setShowOverrideModal: (val: boolean) => void;
  overrideUser: WorkspaceMember | null;
  setOverrideUser: (val: WorkspaceMember | null) => void;
  overrideLoading: boolean;
  overridePermissions: Array<{ permission: string; allowed: boolean; inherited?: boolean }>;
  setOverridePermissions: React.Dispatch<
    React.SetStateAction<Array<{ permission: string; allowed: boolean; inherited?: boolean }>>
  >;
  handleSaveOverrides: () => void;

  // Deletion Approvals Modal
  showApprovalsModal: boolean;
  setShowApprovalsModal: (val: boolean) => void;
  pendingRequests: DeletionRequestItem[];
  approvalsLoading: boolean;
  handleRejectDeletion: (reqId: string) => void;
  handleApproveDeletion: (reqId: string) => void;
}

export default function WorkspaceModals({
  t,
  language,
  projects,
  members,
  showProjModal,
  setShowProjModal,
  projError,
  projLoading,
  newProjName,
  setNewProjName,
  newProjDesc,
  setNewProjDesc,
  handleCreateProject,
  showDeletionRequestModal,
  setShowDeletionRequestModal,
  setDeletionRequestProjectId,
  deletionRequestReason,
  setDeletionRequestReason,
  deletionRequestLoading,
  handleSubmitDeletionRequest,
  showEditProjModal,
  setShowEditProjModal,
  editProjError,
  editProjLoading,
  editProjName,
  setEditProjName,
  editProjDesc,
  setEditProjDesc,
  editProjStatus,
  setEditProjStatus,
  handleUpdateProject,
  centerToast,
  setCenterToast,
  showInviteModal,
  setShowInviteModal,
  memberError,
  memberLoading,
  inviteMode,
  setInviteMode,
  inviteTargetType,
  setInviteTargetType,
  inviteProjectId,
  setInviteProjectId,
  memberEmail,
  setMemberEmail,
  memberRole,
  setMemberRole,
  excelFileName,
  excelEmails,
  excelFileInputRef,
  downloadSampleEmailTemplate,
  handleExcelUpload,
  handleClearExcelFile,
  handleAddMember,
  dialogConfig,
  showRoleMgrModal,
  setShowRoleMgrModal,
  customRoles,
  selectedRole,
  handleSelectRole,
  handleDeleteRole,
  roleFormError,
  roleFormName,
  setRoleFormName,
  roleFormDesc,
  setRoleFormDesc,
  roleFormPermissions,
  setRoleFormPermissions,
  roleFormLoading,
  handleSaveRole,
  showOverrideModal,
  setShowOverrideModal,
  overrideUser,
  setOverrideUser,
  overrideLoading,
  overridePermissions,
  setOverridePermissions,
  handleSaveOverrides,
  showApprovalsModal,
  setShowApprovalsModal,
  pendingRequests,
  approvalsLoading,
  handleRejectDeletion,
  handleApproveDeletion,
}: WorkspaceModalsProps) {
  return (
    <>
      {/* Create Project Modal */}
      {showProjModal && (
        <div className="ui-modal-overlay">
          <div className="w-full max-w-md glass p-8 rounded-2xl relative">
            <h3 className="text-xl font-bold mb-6 font-display text-heading">Tạo Dự án mới</h3>

            {projError && <div className="ui-alert-error mb-4 text-sm">{projError}</div>}

            <form onSubmit={handleCreateProject} className="space-y-4">
              <div>
                <label className="ui-label tracking-wider">Tên Dự án</label>
                <input
                  type="text"
                  required
                  value={newProjName}
                  onChange={(e) => setNewProjName(e.target.value)}
                  placeholder="Ví dụ: App Redesign, Marketing Q3..."
                  className="ui-input px-4 py-2.5 text-sm"
                />
              </div>

              <div>
                <label className="ui-label tracking-wider">Mô tả chi tiết</label>
                <textarea
                  value={newProjDesc}
                  onChange={(e) => setNewProjDesc(e.target.value)}
                  placeholder="Mô tả sơ qua mục tiêu và phạm vi của dự án này..."
                  rows={3}
                  className="ui-input px-4 py-2.5 text-sm resize-none"
                />
              </div>

              <div className="flex gap-3 justify-end mt-6">
                <button
                  type="button"
                  onClick={() => setShowProjModal(false)}
                  className="ui-btn-secondary px-4 py-2 text-sm"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={projLoading}
                  className="ui-btn-primary px-5 py-2 text-sm"
                >
                  {projLoading ? 'Đang tạo...' : 'Tạo'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Deletion Request Modal */}
      {showDeletionRequestModal && (
        <div className="ui-modal-overlay">
          <div className="w-full max-w-md glass p-8 rounded-2xl relative">
            <h3 className="text-xl font-bold mb-4 font-display text-heading">Yêu Cầu Xóa Dự Án</h3>
            <p className="text-xs text-muted mb-6">
              Bạn đang gửi yêu cầu xóa dự án này lên Admin Workspace. Dự án sẽ chuyển sang trạng
              thái chờ duyệt và chỉ bị xóa khi được phê duyệt.
            </p>

            <form onSubmit={handleSubmitDeletionRequest} className="space-y-4">
              <div>
                <label className="ui-label tracking-wider">Lý do yêu cầu xóa *</label>
                <textarea
                  required
                  value={deletionRequestReason}
                  onChange={(e) => setDeletionRequestReason(e.target.value)}
                  placeholder="Mô tả lý do bạn muốn xóa dự án này để Admin Workspace phê duyệt..."
                  rows={4}
                  className="ui-input px-4 py-2.5 text-sm resize-none"
                />
              </div>

              <div className="flex gap-3 justify-end mt-6">
                <button
                  type="button"
                  onClick={() => {
                    setShowDeletionRequestModal(false);
                    setDeletionRequestProjectId(null);
                  }}
                  className="ui-btn-secondary px-4 py-2 text-sm"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={deletionRequestLoading}
                  className="ui-btn-primary px-5 py-2 text-sm bg-rose-600 hover:bg-rose-700 text-white border-transparent"
                >
                  {deletionRequestLoading ? 'Đang gửi...' : 'Gửi yêu cầu'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Edit Project Modal */}
      {showEditProjModal && (
        <div className="ui-modal-overlay">
          <div className="w-full max-w-md glass p-8 rounded-2xl relative">
            <h3 className="text-xl font-bold mb-6 font-display text-heading">Chỉnh sửa Dự án</h3>

            {editProjError && <div className="ui-alert-error mb-4 text-sm">{editProjError}</div>}

            <form onSubmit={handleUpdateProject} className="space-y-4">
              <div>
                <label className="ui-label tracking-wider">Tên Dự án</label>
                <input
                  type="text"
                  required
                  value={editProjName}
                  onChange={(e) => setEditProjName(e.target.value)}
                  className="ui-input px-4 py-2.5 text-sm"
                />
              </div>

              <div>
                <label className="ui-label tracking-wider">Mô tả chi tiết</label>
                <textarea
                  value={editProjDesc}
                  onChange={(e) => setEditProjDesc(e.target.value)}
                  rows={3}
                  className="ui-input px-4 py-2.5 text-sm resize-none"
                />
              </div>

              <div>
                <label className="ui-label tracking-wider">Trạng thái</label>
                <select
                  value={editProjStatus}
                  onChange={(e) => setEditProjStatus(e.target.value)}
                  className="ui-select px-4 py-2.5 text-sm"
                >
                  <option value="ACTIVE">ACTIVE (Đang hoạt động)</option>
                  <option value="COMPLETED">COMPLETED (Hoàn thành)</option>
                  <option value="ARCHIVED">ARCHIVED (Lưu trữ)</option>
                </select>
              </div>

              <div className="flex gap-3 justify-end mt-6">
                <button
                  type="button"
                  onClick={() => setShowEditProjModal(false)}
                  className="ui-btn-secondary px-4 py-2 text-sm"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={editProjLoading}
                  className="ui-btn-primary px-5 py-2 text-sm"
                >
                  {editProjLoading ? 'Đang lưu...' : 'Lưu lại'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Center Screen Floating Toast Notification */}
      {centerToast && (
        <div className="fixed top-12 left-1/2 -translate-x-1/2 z-[100] animate-bounce-in max-w-md w-full px-4 pointer-events-auto">
          <div className="bg-card border-2 border-emerald-500/50 text-foreground p-5 rounded-2xl shadow-2xl flex items-start gap-4 backdrop-blur-md">
            <div className="p-2.5 rounded-xl bg-emerald-500/20 text-emerald-400 shrink-0">
              <CheckCircle2 className="h-6 w-6" />
            </div>
            <div className="flex-1 min-w-0">
              <h4 className="font-bold text-sm text-heading">{centerToast.title}</h4>
              <p className="text-xs text-secondary mt-1 leading-relaxed">{centerToast.message}</p>
            </div>
            <button
              onClick={() => setCenterToast(null)}
              className="text-muted hover:text-foreground p-1 rounded-lg"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>
      )}

      {/* Spacious Invite Member Modal */}
      {showInviteModal && (
        <div className="ui-modal-overlay bg-black/80 backdrop-blur-md z-[60]">
          <div className="w-full max-w-lg bg-card border border-border rounded-2xl relative shadow-2xl overflow-hidden text-foreground">
            <div className="flex items-center justify-between p-6 border-b border-border bg-surface/50">
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-xl bg-primary/10 border border-primary/20">
                  <Users className="h-6 w-6 text-primary" />
                </div>
                <div>
                  <h3 className="text-lg font-bold font-display text-heading">
                    {t('inviteMemberModalTitle')}
                  </h3>
                  <p className="text-xs text-secondary mt-0.5">{t('inviteMemberModalSubtitle')}</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowInviteModal(false)}
                className="ui-btn-ghost p-2 rounded-xl text-secondary hover:text-foreground"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <form onSubmit={handleAddMember} className="p-6 space-y-5">
              {memberError && <div className="ui-alert-error text-xs">{memberError}</div>}

              <div className="flex rounded-xl bg-surface border border-border p-1">
                <button
                  type="button"
                  onClick={() => setInviteMode('SINGLE')}
                  className={`flex-1 py-2 text-xs font-bold rounded-lg transition-all ${
                    inviteMode === 'SINGLE'
                      ? 'bg-primary text-white shadow-sm'
                      : 'text-secondary hover:text-foreground'
                  }`}
                >
                  {t('singleInviteTab')}
                </button>
                <button
                  type="button"
                  onClick={() => setInviteMode('EXCEL')}
                  className={`flex-1 py-2 text-xs font-bold rounded-lg transition-all flex items-center justify-center gap-1.5 ${
                    inviteMode === 'EXCEL'
                      ? 'bg-emerald-600 text-white shadow-sm'
                      : 'text-secondary hover:text-foreground'
                  }`}
                >
                  <FileSpreadsheet className="h-3.5 w-3.5" /> {t('excelInviteTab')}
                </button>
              </div>

              <div>
                <label className="ui-label text-xs font-semibold mb-1.5 block">
                  {t('inviteJoinType')}
                </label>
                <div className="grid grid-cols-2 gap-3">
                  <button
                    type="button"
                    onClick={() => setInviteTargetType('WORKSPACE')}
                    className={`py-3 px-4 rounded-xl border text-xs font-bold transition-all text-center ${
                      inviteTargetType === 'WORKSPACE'
                        ? 'bg-primary/20 border-primary text-primary shadow-sm'
                        : 'bg-surface border-border text-secondary hover:text-foreground'
                    }`}
                  >
                    {t('intoWorkspaceOption')}
                  </button>
                  <button
                    type="button"
                    onClick={() => setInviteTargetType('PROJECT')}
                    className={`py-3 px-4 rounded-xl border text-xs font-bold transition-all text-center ${
                      inviteTargetType === 'PROJECT'
                        ? 'bg-primary/20 border-primary text-primary shadow-sm'
                        : 'bg-surface border-border text-secondary hover:text-foreground'
                    }`}
                  >
                    {t('intoProjectOption')}
                  </button>
                </div>
              </div>

              {inviteTargetType === 'PROJECT' && (
                <div>
                  <label className="ui-label text-xs font-semibold mb-1.5 block">
                    {t('selectSpecificProject')}
                  </label>
                  <select
                    required
                    value={inviteProjectId}
                    onChange={(e) => setInviteProjectId(e.target.value)}
                    className="ui-input px-4 py-3 text-xs w-full rounded-xl"
                  >
                    <option value="">{t('selectProjectPlaceholder')}</option>
                    {projects.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.name}
                      </option>
                    ))}
                  </select>
                </div>
              )}

              {inviteMode === 'SINGLE' ? (
                <div>
                  <label className="ui-label text-xs font-semibold mb-1.5 block">
                    {t('recipientEmailLabel')}
                  </label>
                  <input
                    type="email"
                    required={inviteMode === 'SINGLE'}
                    value={memberEmail}
                    onChange={(e) => setMemberEmail(e.target.value)}
                    placeholder="partner@example.com"
                    className="ui-input px-4 py-3 text-xs w-full rounded-xl"
                  />
                </div>
              ) : (
                <div className="space-y-3">
                  <div className="flex items-center justify-between">
                    <label className="ui-label text-xs font-semibold block">
                      {t('uploadExcelEmailLabel')}
                    </label>
                    <button
                      type="button"
                      onClick={downloadSampleEmailTemplate}
                      className="text-[11px] font-bold text-emerald-400 hover:underline flex items-center gap-1"
                    >
                      <Download className="h-3.5 w-3.5" />{' '}
                      {language === 'vi' ? 'Tải file mẫu (.xlsx)' : 'Download sample (.xlsx)'}
                    </button>
                  </div>

                  {!excelFileName ? (
                    <div className="border-2 border-dashed border-border hover:border-emerald-500/50 bg-surface/50 p-5 rounded-2xl text-center transition-all">
                      <FileSpreadsheet className="h-8 w-8 text-emerald-400 mx-auto mb-2" />
                      <p className="text-xs font-bold text-heading">{t('selectExcelEmailPrompt')}</p>
                      <p className="text-[10px] text-muted mt-1">{t('excelScanNotice')}</p>
                      <input
                        ref={excelFileInputRef}
                        type="file"
                        accept=".xlsx, .xls"
                        onChange={handleExcelUpload}
                        className="mt-3 text-xs file:mr-3 file:py-1.5 file:px-3 file:rounded-xl file:border-0 file:text-xs file:font-bold file:bg-emerald-500/20 file:text-emerald-400 hover:file:bg-emerald-500/30 cursor-pointer"
                      />
                    </div>
                  ) : (
                    <div className="p-4 rounded-2xl bg-emerald-500/10 border border-emerald-500/30 space-y-3">
                      <div className="flex items-center justify-between">
                        <div className="flex items-center gap-3 min-w-0 pr-2">
                          <div className="p-2 rounded-xl bg-emerald-500/20 text-emerald-400 shrink-0">
                            <FileSpreadsheet className="h-5 w-5" />
                          </div>
                          <div className="min-w-0">
                            <p className="text-xs font-bold text-heading truncate">
                              {excelFileName}
                            </p>
                            <p className="text-[11px] font-semibold text-emerald-400 mt-0.5">
                              {t('foundValidEmails')} ({excelEmails.length})
                            </p>
                          </div>
                        </div>

                        <button
                          type="button"
                          onClick={handleClearExcelFile}
                          className="p-1.5 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 text-rose-400 transition-colors shrink-0 flex items-center gap-1 text-xs font-semibold"
                          title="Xóa file"
                        >
                          <Trash className="h-3.5 w-3.5" /> {t('delete')}
                        </button>
                      </div>

                      {excelEmails.length > 0 && (
                        <div className="max-h-28 overflow-y-auto space-y-1 p-2 rounded-xl bg-background/50 border border-emerald-500/20 text-[11px]">
                          <div className="flex flex-wrap gap-1">
                            {excelEmails.map((email, idx) => (
                              <span
                                key={idx}
                                className="px-2 py-0.5 rounded-md bg-emerald-500/20 border border-emerald-500/30 text-emerald-300 font-mono text-[10px]"
                              >
                                {email}
                              </span>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}

              <div>
                <label className="ui-label text-xs font-semibold mb-1.5 block">
                  {t('permissionRoleLabel')}
                </label>
                <select
                  value={memberRole}
                  onChange={(e) => setMemberRole(e.target.value)}
                  className="ui-input px-4 py-3 text-xs w-full rounded-xl"
                >
                  <option value="MEMBER">{t('roleMemberOption')}</option>
                  <option value="VIEWER">{t('roleViewerOption')}</option>
                  <option value="ADMIN">{t('roleAdminOption')}</option>
                </select>
              </div>

              <div className="flex gap-3 justify-end pt-4 border-t border-border mt-6">
                <button
                  type="button"
                  onClick={() => setShowInviteModal(false)}
                  className="ui-btn-secondary px-5 py-2.5 text-xs font-semibold"
                >
                  {t('cancel')}
                </button>
                <button
                  type="submit"
                  disabled={memberLoading}
                  className="ui-btn-primary px-6 py-2.5 text-xs font-bold flex items-center gap-2"
                >
                  {memberLoading ? (
                    <>
                      <div className="animate-spin rounded-full h-3.5 w-3.5 border-2 border-white/20 border-t-white" />
                      {t('sendingBtn')}
                    </>
                  ) : (
                    t('sendInviteNowBtn')
                  )}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Custom Alert/Confirm Modal Dialog */}
      {dialogConfig && dialogConfig.show && (
        <div className="fixed inset-0 z-[300] flex items-center justify-center bg-black/40 dark:bg-black/75 backdrop-blur-md p-4 animate-fadeIn no-print">
          <div className="bg-card/90 border border-border shadow-[0_20px_50px_rgba(0,0,0,0.15)] dark:shadow-[0_20px_50px_rgba(0,0,0,0.7)] backdrop-blur-xl w-full max-w-lg rounded-3xl overflow-hidden p-7 space-y-6 animate-in fade-in zoom-in-95 duration-200 text-foreground">
            <div className="flex items-center gap-4 border-b border-border/80 pb-4.5">
              <div className="p-3 bg-primary/15 border border-primary/25 rounded-2xl text-primary shrink-0">
                <Bell className="h-6 w-6" />
              </div>
              <div>
                <h3 className="text-base font-extrabold text-zinc-100 tracking-wide font-display leading-snug">
                  {dialogConfig.title}
                </h3>
              </div>
            </div>

            <p className="text-sm font-medium text-zinc-200 leading-relaxed bg-surface/60 border border-border/80 p-5 rounded-2xl">
              {dialogConfig.message}
            </p>

            <div className="flex gap-3 justify-end pt-2">
              {dialogConfig.type === 'confirm' ? (
                <>
                  <button
                    type="button"
                    onClick={dialogConfig.onCancel}
                    className="px-5 py-2.5 rounded-xl border border-border hover:bg-hover text-zinc-300 text-xs font-bold transition-all"
                  >
                    Hủy
                  </button>
                  <button
                    type="button"
                    onClick={dialogConfig.onConfirm}
                    className="px-5 py-2.5 rounded-xl bg-primary text-primary-foreground hover:bg-primary-hover text-xs font-bold transition-all shadow-lg shadow-primary/25"
                  >
                    Xác nhận
                  </button>
                </>
              ) : (
                <button
                  type="button"
                  onClick={dialogConfig.onConfirm}
                  className="px-6 py-2.5 rounded-xl bg-primary text-primary-foreground hover:bg-primary-hover text-xs font-bold transition-all shadow-lg shadow-primary/25"
                >
                  OK
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Workspace Custom Roles Management Modal */}
      {showRoleMgrModal && (
        <div className="fixed inset-0 z-[250] flex items-center justify-center bg-black/40 dark:bg-black/75 backdrop-blur-md p-4 animate-fadeIn no-print">
          <div className="bg-card/95 border border-border shadow-2xl backdrop-blur-xl w-full max-w-5xl rounded-3xl overflow-hidden flex flex-col max-h-[90vh] animate-in fade-in zoom-in-95 duration-200 text-foreground">
            <div className="flex items-center justify-between p-6 border-b border-border/80">
              <div className="flex items-center gap-3">
                <div className="p-2.5 bg-primary/10 border border-primary/20 rounded-xl text-primary shrink-0">
                  <Layers className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-lg font-extrabold text-heading tracking-wide font-display">
                    {language === 'vi'
                      ? 'Quản lý Vai trò & Phân quyền'
                      : 'Manage Roles & Permissions'}
                  </h3>
                  <p className="text-secondary text-xs mt-0.5">
                    {language === 'vi'
                      ? 'Thiết lập vai trò tùy chỉnh và phân quyền tương ứng cho các thành viên.'
                      : 'Define custom roles and assign respective permissions to members.'}
                  </p>
                </div>
              </div>
              <button
                onClick={() => {
                  setShowRoleMgrModal(false);
                  handleSelectRole(null);
                }}
                className="text-zinc-400 hover:text-zinc-100 p-2 rounded-full hover:bg-hover transition-colors"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="flex-1 flex flex-col md:flex-row overflow-y-auto md:overflow-hidden min-h-0">
              <div className="w-full md:w-1/3 border-b md:border-b-0 md:border-r border-border/80 p-5 flex flex-col gap-4 overflow-y-auto">
                <div className="flex items-center justify-between">
                  <span className="text-[10px] font-bold uppercase tracking-wider text-muted">
                    {language === 'vi' ? 'Danh sách vai trò' : 'Roles List'}
                  </span>
                  <button
                    onClick={() => handleSelectRole(null)}
                    className="text-xs font-bold text-primary hover:underline flex items-center gap-1 cursor-pointer bg-transparent border-0"
                  >
                    <Plus className="h-3 w-3" />
                    {language === 'vi' ? 'Thêm mới' : 'Add New'}
                  </button>
                </div>

                <div className="space-y-2">
                  <div className="p-3.5 rounded-2xl bg-surface/30 border border-border/50 text-xs opacity-75">
                    <div className="font-extrabold text-heading">ADMIN (System)</div>
                    <div className="text-[10px] text-muted mt-1">
                      Toàn quyền kiểm soát và quản lý Workspace.
                    </div>
                  </div>
                  <div className="p-3.5 rounded-2xl bg-surface/30 border border-border/50 text-xs opacity-75">
                    <div className="font-extrabold text-heading">MEMBER (System)</div>
                    <div className="text-[10px] text-muted mt-1">
                      Tạo/Xem/Cập nhật công việc và dự án được giao.
                    </div>
                  </div>
                  <div className="p-3.5 rounded-2xl bg-surface/30 border border-border/50 text-xs opacity-75">
                    <div className="font-extrabold text-heading">VIEWER (System)</div>
                    <div className="text-[10px] text-muted mt-1">
                      Chỉ xem thông tin và nội dung trong Workspace.
                    </div>
                  </div>

                  {customRoles.map((r) => (
                    <div
                      key={r.id}
                      onClick={() => handleSelectRole(r)}
                      className={`p-3.5 rounded-2xl border text-xs cursor-pointer transition-all flex items-center justify-between ${
                        selectedRole?.id === r.id
                          ? 'bg-primary/10 border-primary text-primary font-bold shadow-sm'
                          : 'bg-surface hover:bg-hover border-border text-foreground'
                      }`}
                    >
                      <div className="min-w-0 flex-1">
                        <div className="font-extrabold truncate">{r.name}</div>
                        <div className="text-[10px] text-muted truncate mt-0.5">
                          {r.description || 'Không có mô tả.'}
                        </div>
                      </div>
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          handleDeleteRole(r.id);
                        }}
                        className="text-zinc-400 hover:text-rose-400 p-1 hover:bg-rose-500/10 rounded transition-colors"
                        title="Xóa vai trò"
                      >
                        <Trash className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  ))}
                </div>
              </div>

              <div className="w-full md:w-2/3 p-6 flex flex-col min-h-0 overflow-y-auto">
                <h4 className="text-sm font-extrabold text-heading mb-4 tracking-wide font-display border-b border-border/50 pb-2">
                  {selectedRole
                    ? language === 'vi'
                      ? `Chỉnh sửa vai trò: ${selectedRole.name}`
                      : `Edit Role: ${selectedRole.name}`
                    : language === 'vi'
                    ? 'Tạo vai trò tùy chỉnh mới'
                    : 'Create New Custom Role'}
                </h4>

                {roleFormError && (
                  <div className="ui-alert-error mb-4 text-xs">{roleFormError}</div>
                )}

                <form onSubmit={handleSaveRole} className="space-y-5 flex-1 flex flex-col">
                  <div className="space-y-4">
                    <div>
                      <label className="ui-label text-xs tracking-wider">Tên vai trò *</label>
                      <input
                        type="text"
                        required
                        value={roleFormName}
                        onChange={(e) => setRoleFormName(e.target.value)}
                        placeholder="Ví dụ: Tech Lead, QA Automation, Product Owner..."
                        className="ui-input text-xs px-4 py-2.5"
                      />
                    </div>
                    <div>
                      <label className="ui-label text-xs tracking-wider">Mô tả vai trò</label>
                      <textarea
                        value={roleFormDesc}
                        onChange={(e) => setRoleFormDesc(e.target.value)}
                        placeholder="Mô tả trách nhiệm hoặc quyền hạn của vai trò này..."
                        className="ui-input text-xs px-4 py-2.5 h-16 min-h-[64px]"
                      />
                    </div>
                  </div>

                  <div className="flex-1 flex flex-col min-h-[250px]">
                    <label className="ui-label text-xs tracking-wider mb-2.5">
                      Thiết lập danh sách quyền
                    </label>
                    <div className="border border-border/80 rounded-2xl overflow-hidden flex-1 max-h-[300px] overflow-y-auto p-4 space-y-3.5 bg-surface/40">
                      {ALL_PERMISSIONS.map((perm) => {
                        const isChecked = roleFormPermissions.includes(perm.key);
                        return (
                          <label
                            key={perm.key}
                            className="flex items-start gap-3 cursor-pointer hover:bg-hover p-2 rounded-xl transition-all"
                          >
                            <input
                              type="checkbox"
                              checked={isChecked}
                              onChange={() => {
                                setRoleFormPermissions((prev) =>
                                  isChecked
                                    ? prev.filter((p) => p !== perm.key)
                                    : [...prev, perm.key]
                                );
                              }}
                              className="mt-0.5 accent-primary h-4 w-4"
                            />
                            <div>
                              <div className="text-xs font-bold text-heading">{perm.label}</div>
                              <div className="text-[10px] text-muted mt-0.5">{perm.desc}</div>
                            </div>
                          </label>
                        );
                      })}
                    </div>
                  </div>

                  <div className="flex justify-end gap-3 pt-4 border-t border-border/80">
                    <button
                      type="button"
                      onClick={() => handleSelectRole(null)}
                      className="px-5 py-2.5 rounded-xl border border-border hover:bg-hover text-secondary text-xs font-bold transition-all"
                    >
                      {language === 'vi' ? 'Hủy' : 'Cancel'}
                    </button>
                    <button
                      type="submit"
                      disabled={roleFormLoading}
                      className="px-5 py-2.5 rounded-xl bg-primary text-primary-foreground hover:bg-primary-hover text-xs font-bold transition-all shadow-lg shadow-primary/25"
                    >
                      {roleFormLoading ? (
                        <div className="animate-spin rounded-full h-3.5 w-3.5 border-2 border-white/20 border-t-white" />
                      ) : language === 'vi' ? (
                        'Lưu vai trò'
                      ) : (
                        'Save Role'
                      )}
                    </button>
                  </div>
                </form>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Member Custom Permissions Override Modal */}
      {showOverrideModal && overrideUser && (
        <div className="fixed inset-0 z-[260] flex items-center justify-center bg-black/40 dark:bg-black/75 backdrop-blur-md p-4 animate-fadeIn no-print">
          <div className="bg-card/95 border border-border shadow-2xl backdrop-blur-xl w-full max-w-2xl rounded-3xl overflow-hidden flex flex-col max-h-[85vh] animate-in fade-in zoom-in-95 duration-200 text-foreground">
            <div className="flex items-center justify-between p-6 border-b border-border/80">
              <div className="flex items-center gap-3">
                <div className="p-2.5 bg-primary/10 border border-primary/20 rounded-xl text-primary shrink-0">
                  <Shield className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-lg font-extrabold text-heading tracking-wide font-display">
                    {language === 'vi'
                      ? `Quyền chi tiết: ${overrideUser.fullname}`
                      : `Detailed Permissions: ${overrideUser.fullname}`}
                  </h3>
                  <p className="text-secondary text-xs mt-0.5">
                    {language === 'vi'
                      ? `Thiết lập quyền tùy chỉnh (Đè/Bổ sung) cho riêng thành viên ${overrideUser.email}.`
                      : `Set custom Allow/Deny overrides specifically for member ${overrideUser.email}.`}
                  </p>
                </div>
              </div>
              <button
                onClick={() => {
                  setShowOverrideModal(false);
                  setOverrideUser(null);
                }}
                className="text-zinc-400 hover:text-zinc-100 p-2 rounded-full hover:bg-hover transition-colors"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto p-6 space-y-4 min-h-0">
              {overrideLoading ? (
                <div className="flex h-48 w-full items-center justify-center">
                  <div className="animate-spin rounded-full h-8 w-8 border-t-2 border-b-2 border-primary"></div>
                </div>
              ) : (
                <div className="space-y-3.5">
                  {overridePermissions.map((perm) => {
                    const pDef = ALL_PERMISSIONS.find((ap) => ap.key === perm.permission);
                    return (
                      <div
                        key={perm.permission}
                        className="flex flex-col sm:flex-row sm:items-center justify-between p-3.5 rounded-2xl border border-border/60 bg-surface/40 hover:bg-surface/60 transition-all text-xs gap-4"
                      >
                        <div className="min-w-0 flex-1">
                          <div className="font-extrabold text-heading">
                            {pDef?.label || perm.permission}
                          </div>
                          <div className="text-[10px] text-muted mt-0.5">{pDef?.desc || ''}</div>
                        </div>

                        <div className="flex items-center gap-1.5 bg-surface-elevated border border-border p-1 rounded-xl shrink-0">
                          <button
                            type="button"
                            onClick={() => {
                              setOverridePermissions((prev) =>
                                prev.map((p) =>
                                  p.permission === perm.permission ? { ...p, inherited: true } : p
                                )
                              );
                            }}
                            className={`px-2.5 py-1 rounded-lg text-[10px] font-extrabold uppercase transition-all ${
                              perm.inherited
                                ? 'bg-primary/15 text-primary border border-primary/25 font-bold'
                                : 'text-muted hover:text-foreground'
                            }`}
                          >
                            {language === 'vi' ? 'Kế thừa' : 'Inherit'}
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setOverridePermissions((prev) =>
                                prev.map((p) =>
                                  p.permission === perm.permission
                                    ? { ...p, inherited: false, allowed: true }
                                    : p
                                )
                              );
                            }}
                            className={`px-2.5 py-1 rounded-lg text-[10px] font-extrabold uppercase transition-all ${
                              !perm.inherited && perm.allowed
                                ? 'bg-emerald-500/20 text-emerald-500 dark:text-emerald-400 border border-emerald-500/20 font-bold'
                                : 'text-muted hover:text-foreground'
                            }`}
                          >
                            {language === 'vi' ? 'Cho phép' : 'Allow'}
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setOverridePermissions((prev) =>
                                prev.map((p) =>
                                  p.permission === perm.permission
                                    ? { ...p, inherited: false, allowed: false }
                                    : p
                                )
                              );
                            }}
                            className={`px-2.5 py-1 rounded-lg text-[10px] font-extrabold uppercase transition-all ${
                              !perm.inherited && !perm.allowed
                                ? 'bg-rose-500/20 text-rose-500 dark:text-rose-400 border border-rose-500/20 font-bold'
                                : 'text-muted hover:text-foreground'
                            }`}
                          >
                            {language === 'vi' ? 'Từ chối' : 'Deny'}
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>

            <div className="p-6 border-t border-border/80 flex justify-end gap-3 bg-surface/20">
              <button
                type="button"
                onClick={() => {
                  setShowOverrideModal(false);
                  setOverrideUser(null);
                }}
                className="px-5 py-2.5 rounded-xl border border-border hover:bg-hover text-zinc-300 text-xs font-bold transition-all"
              >
                {language === 'vi' ? 'Đóng' : 'Close'}
              </button>
              <button
                type="button"
                onClick={handleSaveOverrides}
                disabled={overrideLoading}
                className="px-5 py-2.5 rounded-xl bg-primary text-primary-foreground hover:bg-primary-hover text-xs font-bold transition-all shadow-lg shadow-primary/25"
              >
                {overrideLoading ? (
                  <div className="animate-spin rounded-full h-3.5 w-3.5 border-2 border-white/20 border-t-white" />
                ) : language === 'vi' ? (
                  'Lưu thay đổi'
                ) : (
                  'Save Changes'
                )}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Workspace Deletion Approvals Modal */}
      {showApprovalsModal && (
        <div className="fixed inset-0 z-[260] flex items-center justify-center bg-black/40 dark:bg-black/75 backdrop-blur-md p-4 animate-fadeIn no-print">
          <div className="bg-card/95 border border-border shadow-2xl backdrop-blur-xl w-full max-w-xl rounded-3xl overflow-hidden flex flex-col max-h-[80vh] animate-in fade-in zoom-in-95 duration-200 text-foreground">
            <div className="flex items-center justify-between p-6 border-b border-border/80">
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-2xl bg-rose-500/10 text-rose-400 border border-rose-500/20">
                  <AlertTriangle className="h-5 w-5" />
                </div>
                <div>
                  <h3 className="text-sm font-extrabold text-heading tracking-wide font-display">
                    Danh Sách Yêu Cầu Xóa Dự Án
                  </h3>
                  <p className="text-[11px] text-muted mt-0.5">
                    Phê duyệt hoặc từ chối các yêu cầu xóa dự án từ các Admin Dự án.
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowApprovalsModal(false)}
                className="text-zinc-400 hover:text-zinc-100 p-2 rounded-full hover:bg-hover transition-colors border-0 bg-transparent cursor-pointer"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto p-6 space-y-4 scrollbar-thin">
              {pendingRequests.length === 0 ? (
                <div className="text-center py-12 text-sm text-muted">
                  Không có yêu cầu phê duyệt nào đang chờ xử lý.
                </div>
              ) : (
                pendingRequests.map((req) => {
                  const projName = projects.find((p) => p.id === req.projectId)?.name || 'Dự án';
                  const reqName =
                    members.find((m) => m.userId === req.requesterId)?.fullname || 'Admin Dự án';
                  return (
                    <div
                      key={req.id}
                      className="p-5 rounded-2xl bg-surface/50 border border-border flex flex-col gap-3.5 relative overflow-hidden"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div>
                          <h4 className="text-xs font-black uppercase tracking-wider text-rose-400">
                            Yêu cầu xóa: {projName}
                          </h4>
                          <span className="text-[10px] text-muted mt-0.5 block">
                            Người gửi: <strong className="text-zinc-200">{reqName}</strong> •{' '}
                            {new Date(req.createdAt).toLocaleString('vi-VN')}
                          </span>
                        </div>
                      </div>

                      <div className="bg-surface/80 border border-border-subtle p-3 rounded-xl">
                        <span className="text-[10px] uppercase font-bold text-muted block mb-1">
                          Lý do xóa:
                        </span>
                        <p className="text-xs text-body leading-relaxed whitespace-pre-wrap">
                          {req.reason || 'Không cung cấp lý do.'}
                        </p>
                      </div>

                      <div className="flex justify-end gap-2.5 pt-1">
                        <button
                          type="button"
                          disabled={approvalsLoading}
                          onClick={() => handleRejectDeletion(req.id)}
                          className="px-4 py-2 rounded-xl text-xs font-bold border border-border hover:bg-hover text-zinc-300 transition-all cursor-pointer"
                        >
                          Từ chối
                        </button>
                        <button
                          type="button"
                          disabled={approvalsLoading}
                          onClick={() => handleApproveDeletion(req.id)}
                          className="px-4 py-2 rounded-xl text-xs font-bold bg-rose-600 hover:bg-rose-700 text-white transition-all shadow-md shadow-rose-950/30 flex items-center gap-1 border-0 cursor-pointer"
                        >
                          Phê duyệt xóa
                        </button>
                      </div>
                    </div>
                  );
                })
              )}
            </div>

            <div className="p-6 border-t border-border/80 flex justify-end bg-surface/20">
              <button
                type="button"
                onClick={() => setShowApprovalsModal(false)}
                className="px-5 py-2.5 rounded-xl border border-border hover:bg-hover text-zinc-300 text-xs font-bold transition-all border-0 bg-transparent cursor-pointer"
              >
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
