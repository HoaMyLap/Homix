'use client';

import React, { useState } from 'react';
import {
  CheckSquare,
  Calendar,
  User,
  ArrowUpDown,
  Plus,
  AlertCircle,
  CheckCircle2,
  Clock,
} from 'lucide-react';
import { Task, KanbanColumn } from './types';

interface KanbanListViewProps {
  columns: KanbanColumn[];
  tasks: Task[];
  language: string;
  canCreateTask: boolean;
  canEditTask: boolean;
  getTasksByStatus: (status: string) => Task[];
  getMemberName: (userId: string | null) => string;
  onOpenCreateModal: (status: string) => void;
  onSelectTask: (task: Task) => void;
  onQuickStatusChange?: (taskId: string, newStatus: string) => void;
}

export default function KanbanListView({
  columns,
  tasks,
  language,
  canCreateTask,
  canEditTask,
  getTasksByStatus,
  getMemberName,
  onOpenCreateModal,
  onSelectTask,
  onQuickStatusChange,
}: KanbanListViewProps) {
  const [sortBy, setSortBy] = useState<'position' | 'priority' | 'dueDate' | 'status'>('position');
  const [sortAsc, setSortAsc] = useState(true);
  const [nowTimestamp] = useState(() => Date.now());

  const filteredRootTasks = columns.flatMap((col) => getTasksByStatus(col.id));

  const priorityRank: Record<string, number> = {
    URGENT: 4,
    HIGH: 3,
    MEDIUM: 2,
    LOW: 1,
  };

  const statusRank: Record<string, number> = {
    TODO: 1,
    IN_PROGRESS: 2,
    DONE: 3,
  };

  const sortedTasks = [...filteredRootTasks].sort((a, b) => {
    let cmp = 0;
    if (sortBy === 'priority') {
      cmp = (priorityRank[b.priority] || 0) - (priorityRank[a.priority] || 0);
    } else if (sortBy === 'dueDate') {
      const da = a.dueDate ? new Date(a.dueDate).getTime() : Number.MAX_SAFE_INTEGER;
      const db = b.dueDate ? new Date(b.dueDate).getTime() : Number.MAX_SAFE_INTEGER;
      cmp = da - db;
    } else if (sortBy === 'status') {
      cmp = (statusRank[a.status] || 0) - (statusRank[b.status] || 0);
    } else {
      cmp = a.position - b.position;
    }
    return sortAsc ? cmp : -cmp;
  });

  const handleSort = (field: 'position' | 'priority' | 'dueDate' | 'status') => {
    if (sortBy === field) {
      setSortAsc(!sortAsc);
    } else {
      setSortBy(field);
      setSortAsc(true);
    }
  };

  const getPriorityBadge = (priority: string) => {
    switch (priority) {
      case 'URGENT':
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-black uppercase bg-rose-500/15 text-rose-400 border border-rose-500/30">
            <AlertCircle className="h-3 w-3" />
            {language === 'vi' ? 'Khẩn cấp' : 'Urgent'}
          </span>
        );
      case 'HIGH':
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-bold uppercase bg-amber-500/15 text-amber-400 border border-amber-500/30">
            {language === 'vi' ? 'Cao' : 'High'}
          </span>
        );
      case 'LOW':
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-bold uppercase bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
            {language === 'vi' ? 'Thấp' : 'Low'}
          </span>
        );
      default:
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-bold uppercase bg-cyan-500/15 text-cyan-400 border border-cyan-500/30">
            {language === 'vi' ? 'Trung bình' : 'Medium'}
          </span>
        );
    }
  };

  const getStatusBadgeStyle = (status: string) => {
    if (status === 'DONE') {
      return 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30';
    }
    if (status === 'IN_PROGRESS') {
      return 'bg-cyan-500/15 text-cyan-400 border-cyan-500/30';
    }
    return 'bg-violet-500/15 text-violet-400 border-violet-500/30';
  };

  return (
    <main className="max-w-7xl w-full mx-auto px-6 mt-3 relative z-10">
      <div className="glass rounded-2xl border border-border overflow-hidden shadow-lg">
        {/* Top Summary Bar */}
        <div className="px-5 py-3.5 border-b border-border-subtle flex flex-wrap items-center justify-between gap-3 bg-surface/50">
          <div className="flex items-center gap-3 text-xs font-bold text-secondary">
            <span>
              {language === 'vi' ? 'Tổng số công việc:' : 'Total tasks:'}{' '}
              <strong className="text-heading">{sortedTasks.length}</strong>
            </span>
            <span className="text-border">|</span>
            <span className="text-emerald-400 flex items-center gap-1">
              <CheckCircle2 className="h-3.5 w-3.5" />
              {sortedTasks.filter((t) => t.status === 'DONE').length}{' '}
              {language === 'vi' ? 'hoàn thành' : 'done'}
            </span>
            <span className="text-cyan-400 flex items-center gap-1">
              <Clock className="h-3.5 w-3.5" />
              {sortedTasks.filter((t) => t.status === 'IN_PROGRESS').length}{' '}
              {language === 'vi' ? 'đang thực hiện' : 'in progress'}
            </span>
          </div>

          {canCreateTask && (
            <button
              type="button"
              onClick={() => onOpenCreateModal('TODO')}
              className="ui-btn-primary px-3 py-1.5 rounded-xl text-xs font-bold flex items-center gap-1.5 cursor-pointer"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>{language === 'vi' ? 'Thêm công việc' : 'Add Task'}</span>
            </button>
          )}
        </div>

        {/* Responsive Table */}
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-border bg-surface/80 text-[11px] font-black uppercase tracking-wider text-secondary">
                <th className="py-3.5 px-5 min-w-[260px]">
                  {language === 'vi' ? 'Tiêu đề công việc' : 'Task Title'}
                </th>
                <th className="py-3.5 px-4 w-40">
                  <button
                    type="button"
                    onClick={() => handleSort('status')}
                    className="inline-flex items-center gap-1 hover:text-primary transition-colors cursor-pointer uppercase"
                  >
                    <span>{language === 'vi' ? 'Trạng thái' : 'Status'}</span>
                    <ArrowUpDown className="h-3 w-3" />
                  </button>
                </th>
                <th className="py-3.5 px-4 w-36">
                  <button
                    type="button"
                    onClick={() => handleSort('priority')}
                    className="inline-flex items-center gap-1 hover:text-primary transition-colors cursor-pointer uppercase"
                  >
                    <span>{language === 'vi' ? 'Mức ưu tiên' : 'Priority'}</span>
                    <ArrowUpDown className="h-3 w-3" />
                  </button>
                </th>
                <th className="py-3.5 px-4 w-44">
                  {language === 'vi' ? 'Người phụ trách' : 'Assignee'}
                </th>
                <th className="py-3.5 px-4 w-40">
                  <button
                    type="button"
                    onClick={() => handleSort('dueDate')}
                    className="inline-flex items-center gap-1 hover:text-primary transition-colors cursor-pointer uppercase"
                  >
                    <span>{language === 'vi' ? 'Hạn chót' : 'Due Date'}</span>
                    <ArrowUpDown className="h-3 w-3" />
                  </button>
                </th>
                <th className="py-3.5 px-4 w-28 text-center">
                  {language === 'vi' ? 'Việc con' : 'Subtasks'}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border-subtle text-xs">
              {sortedTasks.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-12 text-center text-muted">
                    {language === 'vi'
                      ? 'Không có công việc nào khớp với bộ lọc hiện tại.'
                      : 'No tasks match the current filter.'}
                  </td>
                </tr>
              ) : (
                sortedTasks.map((task) => {
                  const childSubtasks = tasks.filter((s) => s.parentTaskId === task.id);
                  const doneSubtasks = childSubtasks.filter((s) => s.status === 'DONE').length;
                  const isOverdue =
                    task.dueDate &&
                    task.status !== 'DONE' &&
                    new Date(task.dueDate).getTime() < nowTimestamp;

                  return (
                    <tr
                      key={task.id}
                      onClick={() => onSelectTask(task)}
                      className="hover:bg-surface/60 transition-colors cursor-pointer group"
                    >
                      {/* Title & Description */}
                      <td className="py-3.5 px-5">
                        <div className="font-bold text-heading group-hover:text-primary transition-colors line-clamp-1">
                          {task.title}
                        </div>
                        {task.description && (
                          <div className="text-[11px] text-secondary line-clamp-1 mt-0.5">
                            {task.description}
                          </div>
                        )}
                      </td>

                      {/* Status */}
                      <td
                        className="py-3.5 px-4"
                        onClick={(e) => {
                          if (canEditTask && onQuickStatusChange) {
                            e.stopPropagation();
                          }
                        }}
                      >
                        {canEditTask && onQuickStatusChange ? (
                          <select
                            value={task.status}
                            aria-label={language === 'vi' ? 'Đổi trạng thái công việc' : 'Change task status'}
                            onChange={(e) => onQuickStatusChange(task.id, e.target.value)}
                            className={`px-2.5 py-1 rounded-lg text-[11px] font-bold border focus:outline-none cursor-pointer ${getStatusBadgeStyle(
                              task.status
                            )}`}
                          >
                            <option value="TODO" className="bg-card text-foreground">
                              {language === 'vi' ? 'Cần làm' : 'To Do'}
                            </option>
                            <option value="IN_PROGRESS" className="bg-card text-foreground">
                              {language === 'vi' ? 'Đang làm' : 'In Progress'}
                            </option>
                            <option value="DONE" className="bg-card text-foreground">
                              {language === 'vi' ? 'Đã xong' : 'Done'}
                            </option>
                          </select>
                        ) : (
                          <span
                            className={`inline-block px-2.5 py-1 rounded-lg text-[11px] font-bold border ${getStatusBadgeStyle(
                              task.status
                            )}`}
                          >
                            {task.status === 'DONE'
                              ? language === 'vi'
                                ? 'Đã xong'
                                : 'Done'
                              : task.status === 'IN_PROGRESS'
                              ? language === 'vi'
                                ? 'Đang làm'
                                : 'In Progress'
                              : language === 'vi'
                              ? 'Cần làm'
                              : 'To Do'}
                          </span>
                        )}
                      </td>

                      {/* Priority */}
                      <td className="py-3.5 px-4">{getPriorityBadge(task.priority)}</td>

                      {/* Assignee */}
                      <td className="py-3.5 px-4">
                        <div className="inline-flex items-center gap-2 text-secondary">
                          <div className="h-6 w-6 rounded-full bg-primary/15 border border-primary/30 flex items-center justify-center text-[10px] font-bold text-primary shrink-0">
                            {task.assigneeId ? (
                              getMemberName(task.assigneeId).charAt(0).toUpperCase()
                            ) : (
                              <User className="h-3 w-3 text-muted" />
                            )}
                          </div>
                          <span className="truncate max-w-[120px] font-medium text-foreground">
                            {getMemberName(task.assigneeId)}
                          </span>
                        </div>
                      </td>

                      {/* Due Date */}
                      <td className="py-3.5 px-4">
                        {task.dueDate ? (
                          <span
                            className={`inline-flex items-center gap-1.5 text-[11px] font-semibold px-2 py-0.5 rounded-md ${
                              isOverdue
                                ? 'bg-rose-500/15 text-rose-400 border border-rose-500/30'
                                : 'text-secondary'
                            }`}
                          >
                            <Calendar className="h-3 w-3 shrink-0" />
                            {new Date(task.dueDate).toLocaleDateString(
                              language === 'vi' ? 'vi-VN' : 'en-US'
                            )}
                          </span>
                        ) : (
                          <span className="text-muted text-[11px]">—</span>
                        )}
                      </td>

                      {/* Subtasks */}
                      <td className="py-3.5 px-4 text-center">
                        {childSubtasks.length > 0 ? (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-surface border border-border text-[11px] font-bold text-secondary">
                            <CheckSquare className="h-3 w-3 text-primary" />
                            {doneSubtasks}/{childSubtasks.length}
                          </span>
                        ) : (
                          <span className="text-muted text-[11px]">—</span>
                        )}
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>
    </main>
  );
}
