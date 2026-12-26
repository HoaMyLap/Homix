'use client';

import React from 'react';
import Link from 'next/link';
import { Lock, Sparkles, Shield, X, ArrowRight, Check } from 'lucide-react';
import { useLanguage } from '@/lib/i18n';

export interface UpgradeModalProps {
  isOpen: boolean;
  onClose: () => void;
  requiredPlan?: 'PRO' | 'ENTERPRISE';
  featureTitle?: string;
  description?: string;
}

export default function UpgradeModal({
  isOpen,
  onClose,
  requiredPlan = 'PRO',
  featureTitle,
  description,
}: UpgradeModalProps) {
  const { language } = useLanguage();
  if (!isOpen) return null;

  const isEnt = requiredPlan === 'ENTERPRISE';
  const highlights = isEnt
    ? language === 'vi'
      ? [
          'Tất cả tính năng của gói PRO',
          'AI không giới hạn & luồng xử lý ưu tiên',
          'Phân quyền RBAC Ma trận Tùy chỉnh & Overrides',
          '100 GB lưu trữ MinIO S3',
        ]
      : [
          'All PRO plan features included',
          'Unlimited priority AI Assistant queue',
          'Custom RBAC Role Matrix & Member Overrides',
          '100 GB MinIO S3 storage',
        ]
    : language === 'vi'
      ? [
          'Workspace & Dự án không giới hạn',
          'Trợ lý AI 30 lượt/ngày/WS (Subtasks, Báo cáo & Smart Search)',
          'Nhập / Xuất Excel (.xlsx) & Xuất báo cáo PDF',
          '10 GB lưu trữ MinIO S3',
        ]
      : [
          'Unlimited Workspaces & Projects',
          'AI Assistant 30 req/day/WS (Subtasks, Report & Smart Search)',
          'Batch Excel (.xlsx) Import/Export & PDF Reports',
          '10 GB MinIO S3 storage',
        ];

  return (
    <div
      className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-in fade-in duration-150"
      role="dialog"
      aria-modal="true"
      onClick={onClose}
    >
      <div
        className="w-full max-w-md rounded-3xl border border-border bg-surface p-6 shadow-2xl relative"
        onClick={(e) => e.stopPropagation()}
      >
        <button
          type="button"
          onClick={onClose}
          className="absolute top-4 right-4 p-1.5 rounded-xl text-muted hover:text-heading hover:bg-hover transition-colors cursor-pointer"
          aria-label="Close"
        >
          <X className="h-4 w-4" />
        </button>

        <div className="flex items-center gap-3 mb-4">
          <div
            className={`p-3 rounded-2xl border ${
              isEnt
                ? 'bg-amber-500/10 border-amber-500/20 text-amber-400'
                : 'bg-primary/10 border-primary/20 text-primary'
            }`}
          >
            {isEnt ? <Shield className="h-6 w-6" /> : <Sparkles className="h-6 w-6" />}
          </div>
          <div>
            <div className="flex items-center gap-1.5">
              <Lock className="h-3.5 w-3.5 text-muted" />
              <span
                className={`text-[10px] font-black uppercase tracking-widest px-2 py-0.5 rounded-full ${
                  isEnt
                    ? 'bg-amber-500/15 text-amber-400'
                    : 'bg-primary/15 text-primary'
                }`}
              >
                {requiredPlan}
              </span>
            </div>
            <h3 className="text-lg font-bold font-display text-heading mt-0.5">
              {featureTitle ||
                (language === 'vi'
                  ? `Tính năng yêu cầu gói ${requiredPlan}`
                  : `Requires ${requiredPlan} Plan`)}
            </h3>
          </div>
        </div>

        <p className="text-xs text-secondary leading-relaxed">
          {description ||
            (language === 'vi'
              ? `Tính năng này áp dụng theo gói của Chủ sở hữu Workspace. Vui lòng nâng cấp lên gói ${requiredPlan} để mở khóa đầy đủ.`
              : `This feature follows the Workspace Owner's subscription plan. Upgrade to ${requiredPlan} to unlock it.`)}
        </p>

        <ul className="mt-4 space-y-2 rounded-2xl bg-background/60 border border-border-subtle p-4">
          {highlights.map((item) => (
            <li key={item} className="flex items-center gap-2 text-xs text-heading">
              <Check className="h-3.5 w-3.5 text-emerald-400 shrink-0" />
              <span>{item}</span>
            </li>
          ))}
        </ul>

        <div className="mt-5 flex items-center gap-2.5">
          <button
            type="button"
            onClick={onClose}
            className="flex-1 py-2.5 rounded-2xl border border-border text-xs font-semibold text-secondary hover:text-heading hover:bg-hover transition-colors cursor-pointer"
          >
            {language === 'vi' ? 'Để sau' : 'Later'}
          </button>
          <Link
            href="/pricing"
            onClick={onClose}
            className="flex-1 ui-btn-primary py-2.5 rounded-2xl text-xs font-bold flex items-center justify-center gap-1.5"
          >
            <span>{language === 'vi' ? 'Xem bảng giá' : 'View Pricing'}</span>
            <ArrowRight className="h-3.5 w-3.5" />
          </Link>
        </div>
      </div>
    </div>
  );
}
