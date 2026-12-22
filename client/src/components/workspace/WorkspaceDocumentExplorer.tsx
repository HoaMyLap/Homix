'use client';

import React from 'react';
import {
  Plus,
  Folder,
  Trash,
  X,
  Upload,
  Download,
  FolderOpen,
  FileText,
  Image as ImageIcon,
} from 'lucide-react';
import { DocFolderItem, DocFileItem } from './types';

interface WorkspaceDocumentExplorerProps {
  docCurrentPath: Array<{ id: string; name: string; type: string; projectId?: string }>;
  docFolders: DocFolderItem[];
  docFiles: DocFileItem[];
  isLoadingDocs: boolean;
  isUploadingDoc: boolean;
  showCreateDocFolderModal: boolean;
  newDocFolderName: string;
  canUpload?: boolean;
  canDelete?: boolean;
  currentUserId?: string | null;
  setShowCreateDocFolderModal: (val: boolean) => void;
  setNewDocFolderName: (val: string) => void;
  handleNavigateBreadcrumb: (index: number) => void;
  handleUploadDocFile: (e: React.ChangeEvent<HTMLInputElement>) => void;
  handleOpenFolder: (folder: DocFolderItem) => void;
  handleDeleteDocFolder: (folderId: string) => void;
  handleDeleteDocFile: (fileId: string) => void;
  handleCreateDocFolder: (e: React.FormEvent) => void;
}

export default function WorkspaceDocumentExplorer({
  docCurrentPath,
  docFolders,
  docFiles,
  isLoadingDocs,
  isUploadingDoc,
  showCreateDocFolderModal,
  newDocFolderName,
  canUpload = true,
  canDelete = false,
  setShowCreateDocFolderModal,
  setNewDocFolderName,
  handleNavigateBreadcrumb,
  handleUploadDocFile,
  handleOpenFolder,
  handleDeleteDocFolder,
  handleDeleteDocFile,
  handleCreateDocFolder,
}: WorkspaceDocumentExplorerProps) {
  return (
    <div className="glass p-6 rounded-2xl border border-border space-y-6">
      {/* Header / Breadcrumbs */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-border-subtle/50 pb-4">
        <div className="flex flex-wrap items-center gap-1.5 text-xs text-zinc-400 font-semibold">
          {docCurrentPath.map((item, idx) => (
            <React.Fragment key={item.id}>
              {idx > 0 && <span className="text-zinc-500">/</span>}
              <button
                type="button"
                onClick={() => handleNavigateBreadcrumb(idx)}
                className={`hover:text-primary border-0 bg-transparent cursor-pointer font-bold transition-all ${
                  idx === docCurrentPath.length - 1 ? 'text-primary underline' : 'text-zinc-400'
                }`}
              >
                {item.name.replace('📁 ', '')}
              </button>
            </React.Fragment>
          ))}
        </div>

        {/* Actions (Only in Workspace files folder view and when user has upload permission) */}
        {canUpload &&
          (docCurrentPath[docCurrentPath.length - 1].type === 'system_workspace' ||
            docCurrentPath[docCurrentPath.length - 1].type === 'workspace_folder') && (
          <div className="flex items-center gap-2">
            <label className="ui-btn-secondary px-3 py-1.5 text-[11px] font-bold flex items-center gap-1.5 cursor-pointer hover:bg-primary/5 active:scale-95 transition-all rounded-xl border border-border">
              <Upload className="h-3.5 w-3.5" />
              {isUploadingDoc ? 'Đang tải...' : 'Tải lên tệp'}
              <input
                type="file"
                className="hidden"
                onChange={handleUploadDocFile}
                disabled={isUploadingDoc}
              />
            </label>
            <button
              type="button"
              onClick={() => setShowCreateDocFolderModal(true)}
              className="ui-btn-primary px-3 py-1.5 text-[11px] font-bold flex items-center gap-1 hover:scale-102 active:scale-95 transition-all border-0 rounded-xl cursor-pointer"
            >
              <Plus className="h-3.5 w-3.5" />
              Tạo thư mục
            </button>
          </div>
        )}
      </div>

      {isLoadingDocs ? (
        <div className="flex flex-col items-center justify-center py-16 text-zinc-500 text-xs gap-2">
          <div className="animate-spin rounded-full h-6 w-6 border-2 border-primary/20 border-t-primary" />
          Đang tải danh sách tài liệu...
        </div>
      ) : docFolders.length === 0 && docFiles.length === 0 ? (
        <div className="text-center py-16 text-zinc-400 dark:text-zinc-500 text-sm">
          <FolderOpen className="h-10 w-10 opacity-30 mx-auto mb-3" />
          Thư mục này hiện tại trống.
        </div>
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-4">
          {/* Render Folders */}
          {docFolders.map((folder) => (
            <div
              key={folder.id}
              onClick={() => handleOpenFolder(folder)}
              className="glass border border-border/85 hover:border-primary/40 p-4 rounded-xl flex items-center justify-between group cursor-pointer hover:shadow-md transition-all active:scale-[0.99]"
            >
              <div className="flex items-center gap-3 min-w-0">
                <Folder className="h-8 w-8 text-amber-500 shrink-0 fill-amber-500/20" />
                <div className="min-w-0">
                  <h4 className="text-xs font-bold text-heading truncate group-hover:text-primary transition-colors">
                    {folder.name.replace('📁 ', '')}
                  </h4>
                  <p className="text-[10px] text-muted truncate mt-0.5">Thư mục</p>
                </div>
              </div>
              {folder.type === 'workspace_folder' && canDelete && (
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    handleDeleteDocFolder(folder.id);
                  }}
                  className="p-1 rounded hover:bg-rose-500/10 text-muted hover:text-rose-500 transition-all opacity-0 group-hover:opacity-100 border-0 bg-transparent cursor-pointer"
                >
                  <Trash className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          ))}

          {/* Render Files */}
          {docFiles.map((file) => {
            const isImg = file.type && file.type.startsWith('image/');
            return (
              <div
                key={file.id}
                className="glass border border-border/85 hover:border-primary/40 p-4 rounded-xl flex flex-col justify-between group hover:shadow-md transition-all"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-3 min-w-0">
                    {isImg ? (
                      <ImageIcon className="h-8 w-8 text-indigo-400 shrink-0" />
                    ) : (
                      <FileText className="h-8 w-8 text-blue-400 shrink-0" />
                    )}
                    <div className="min-w-0">
                      <h4 className="text-xs font-bold text-heading truncate" title={file.name}>
                        {file.name}
                      </h4>
                      <span className="text-[9px] text-zinc-500">
                        {(file.size / 1024).toFixed(1)} KB
                      </span>
                    </div>
                  </div>

                  <div className="flex items-center gap-1 shrink-0">
                    <a
                      href={file.url}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="p-1 rounded hover:bg-primary/10 text-muted hover:text-primary transition-all"
                      title="Mở tệp/Tải xuống"
                    >
                      <Download className="h-3.5 w-3.5" />
                    </a>
                    {canDelete &&
                      (docCurrentPath.length === 0 ||
                        docCurrentPath[docCurrentPath.length - 1]?.type === 'workspace_folder') && (
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          handleDeleteDocFile(file.id);
                        }}
                        className="p-1 rounded hover:bg-rose-500/10 text-muted hover:text-rose-500 transition-all opacity-0 group-hover:opacity-100 border-0 bg-transparent cursor-pointer"
                      >
                        <Trash className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                </div>

                <div className="text-[9px] text-muted border-t border-border-subtle/80 mt-3 pt-2 flex items-center justify-between">
                  <span>
                    {new Date(file.uploadedAt || file.createdAt || '').toLocaleDateString('vi-VN')}
                  </span>
                  {file.source && (
                    <span className="text-zinc-500 italic max-w-[120px] truncate">
                      {file.source}
                    </span>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Create Folder Modal */}
      {showCreateDocFolderModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-in fade-in duration-200">
          <div className="bg-[#f4f2f7] dark:bg-[#0e0c14] border border-[#e1dbe9] dark:border-[#221c2e] w-full max-w-md rounded-2xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-heading">Tạo thư mục mới</h3>
              <button
                type="button"
                onClick={() => setShowCreateDocFolderModal(false)}
                className="p-1 rounded hover:bg-muted text-muted hover:text-foreground border-0 bg-transparent cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <form onSubmit={handleCreateDocFolder} className="space-y-4">
              <div className="space-y-1.5">
                <label className="text-xs font-bold text-muted">Tên thư mục</label>
                <input
                  type="text"
                  required
                  value={newDocFolderName}
                  onChange={(e) => setNewDocFolderName(e.target.value)}
                  placeholder="Nhập tên thư mục..."
                  className="ui-input w-full px-3.5 py-2 text-xs bg-white dark:bg-[#1a1626] border border-[#cbd3e3] dark:border-[#353043] rounded-xl focus:outline-none"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowCreateDocFolderModal(false)}
                  className="ui-btn-secondary px-4 py-2 text-xs font-bold rounded-xl border border-border cursor-pointer bg-transparent"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  className="ui-btn-primary px-4 py-2 text-xs font-bold rounded-xl border-0 cursor-pointer text-white bg-primary"
                >
                  Tạo thư mục
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
