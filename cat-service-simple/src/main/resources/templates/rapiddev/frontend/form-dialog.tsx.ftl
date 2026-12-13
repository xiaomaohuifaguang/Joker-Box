<#assign hasDatetime = false>
<#assign hasTime = false>
<#assign hasBoolean = false>
<#assign hasLargeText = false>
<#assign hasInput = false>
<#list createFields as f>
<#if f.dataType == "datetime" || f.dataType == "timestamp">
<#assign hasDatetime = true>
<#assign hasInput = true>
<#elseif f.dataType == "time">
<#assign hasTime = true>
<#assign hasInput = true>
<#elseif f.tsType == "boolean">
<#assign hasBoolean = true>
<#elseif f.largeText>
<#assign hasLargeText = true>
<#else>
<#assign hasInput = true>
</#if>
</#list>
<#assign needNormalizeTime = (hasDatetime || hasTime)>
"use client";

import { useEffect, useState } from "react";
<#if hasDatetime>
import { format } from "date-fns";
import { CalendarIcon, X } from "lucide-react";
</#if>
import { toast } from "sonner";
import {
  add${entityName},
  get${entityName}Info,
  update${entityName},
} from "@/lib/api/${entityVarName}";
import { ApiError } from "@/lib/api";
<#if hasDatetime>
import { cn } from "@/lib/utils";
</#if>
import { Button } from "@/components/ui/button";
<#if hasDatetime>
import { Calendar } from "@/components/ui/calendar";
</#if>
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
<#if hasInput>
import { Input } from "@/components/ui/input";
</#if>
<#if (createFields?size > 0)>
import { Label } from "@/components/ui/label";
</#if>
<#if hasDatetime>
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover";
</#if>
import { Skeleton } from "@/components/ui/skeleton";
<#if hasBoolean>
import { Switch } from "@/components/ui/switch";
</#if>
<#if hasLargeText>
import { Textarea } from "@/components/ui/textarea";
</#if>
import type { ${entityName} } from "@/types";

// 表单内部状态：数字列暂存为 string（便于输入空值与小数），提交时再转为 number / undefined。
interface ${entityName}FormState {
<#list createFields as f>
  ${f.fieldName}: <#if f.tsType == "boolean">boolean<#else>string</#if>;
</#list>
}

const EMPTY: ${entityName}FormState = {
<#list createFields as f>
  ${f.fieldName}: <#if f.tsType == "boolean">false<#else>""</#if>,
</#list>
};
<#if needNormalizeTime>

// 将 <Input type="time" step="1" /> 的值规范为 HH:mm:ss（部分浏览器秒为 0 时仅返回 HH:mm）。
function normalizeTime(value: string): string {
  const v = value.trim();
  if (!v) return "";
  return v.length === 5 ? `${r"${v}"}:00` : v;
}
</#if>
<#if hasDatetime>

// 解析 yyyy-MM-dd HH:mm:ss 为 Date 供 Calendar 回显。
function parseDateTime(value: string): Date | undefined {
  if (!value) return undefined;
  const d = new Date(value.replace(" ", "T"));
  return Number.isNaN(d.getTime()) ? undefined : d;
}
</#if>

// 新增 / 编辑${tableComment}。editing 非 null 时为编辑：开弹窗即 loading，GET ${routePath}/info 回填全量。
export function ${entityName}FormDialog({
  open,
  onOpenChange,
  editing,
  onSuccess,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: ${entityName} | null;
  onSuccess: () => void;
}) {
  const [form, setForm] = useState<${entityName}FormState>(EMPTY);
  const [busy, setBusy] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  // 详情加载失败标记：失败时不展示空表单，防止误保存覆盖已有数据。
  const [infoError, setInfoError] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
<#if hasDatetime>
  const [openDatePicker, setOpenDatePicker] = useState<string | null>(null);
</#if>

  const editingId = editing?.${primaryKey.fieldName} ?? null;
  const [prev, setPrev] = useState<{ open: boolean; id: ${primaryKey.tsType} | null }>({
    open: false,
    id: null,
  });
  if (prev.open !== open || prev.id !== editingId) {
    setPrev({ open, id: editingId });
    if (open) {
      setDetailLoading(!!editing);
      setInfoError(false);
      setForm(EMPTY);
<#if hasDatetime>
      setOpenDatePicker(null);
</#if>
    }
  }

  useEffect(() => {
    if (!open || editingId == null) return;
    let cancelled = false;
    get${entityName}Info(editingId)
      .then((d) => {
        if (cancelled) return;
        setForm({
<#list createFields as f>
<#if f.sensitive>
          // 敏感字段接口不回显，留空表示不修改
          ${f.fieldName}: <#if f.tsType == "boolean">false<#else>""</#if>,
<#elseif f.tsType == "boolean">
          ${f.fieldName}: Boolean(d.${f.fieldName}),
<#elseif f.tsType == "number">
          ${f.fieldName}: d.${f.fieldName} != null ? String(d.${f.fieldName}) : "",
<#else>
          ${f.fieldName}: d.${f.fieldName} ?? "",
</#if>
</#list>
        });
      })
      .catch((err) => {
        if (!cancelled) {
          toast.error(err instanceof ApiError ? err.message : "加载详情失败");
          setInfoError(true);
        }
      })
      .finally(() => {
        if (!cancelled) setDetailLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [open, editingId, reloadKey]);
<#if (createFields?size > 0)>

  function set<K extends keyof ${entityName}FormState>(
    key: K,
    value: ${entityName}FormState[K],
  ) {
    setForm((f) => ({ ...f, [key]: value }));
  }
</#if>

  async function submit() {
<#if !primaryKey.autoIncrement>
    if (!editing) {
<#if primaryKey.tsType == "number">
      if (!form.${primaryKey.fieldName}.trim() || !Number.isFinite(Number(form.${primaryKey.fieldName}))) {
        toast.error("请输入有效的${primaryKey.comment}");
        return;
      }
<#else>
      if (!form.${primaryKey.fieldName}.trim()) {
        toast.error("请输入${primaryKey.comment}");
        return;
      }
</#if>
    }
</#if>
<#list updateFields as f>
<#if !f.nullable && f.sensitive && f.tsType != "boolean">
    if (!editing && !form.${f.fieldName}.trim()) {
      toast.error("请输入${f.comment}");
      return;
    }
<#elseif !f.nullable && f.tsType != "boolean">
<#if f.tsType == "number">
    if (!form.${f.fieldName}.trim() || !Number.isFinite(Number(form.${f.fieldName}))) {
      toast.error("请输入有效的${f.comment}");
      return;
    }
<#elseif f.dataType == "date" || f.dataType == "time" || f.dataType == "datetime" || f.dataType == "timestamp">
    if (!form.${f.fieldName}.trim()) {
      toast.error("请选择${f.comment}");
      return;
    }
<#else>
    if (!form.${f.fieldName}.trim()) {
      toast.error("请输入${f.comment}");
      return;
    }
</#if>
<#elseif f.nullable && f.tsType == "number">
    const ${f.fieldName}Value = form.${f.fieldName}.trim() ? Number(form.${f.fieldName}) : undefined;
    if (${f.fieldName}Value !== undefined && !Number.isFinite(${f.fieldName}Value)) {
      toast.error("请输入有效的${f.comment}");
      return;
    }
</#if>
</#list>

    const commonPayload = {
<#list updateFields as f>
<#if !(!f.nullable && f.sensitive)>
<#if f.tsType == "boolean">
      ${f.fieldName}: form.${f.fieldName},
<#elseif f.tsType == "number">
<#if f.nullable>
      ${f.fieldName}: ${f.fieldName}Value,
<#else>
      ${f.fieldName}: Number(form.${f.fieldName}),
</#if>
<#elseif f.dataType == "time">
<#if f.nullable>
      ${f.fieldName}: normalizeTime(form.${f.fieldName}) || undefined,
<#else>
      ${f.fieldName}: normalizeTime(form.${f.fieldName}),
</#if>
<#else>
<#if f.nullable || f.sensitive>
      ${f.fieldName}: form.${f.fieldName}.trim() || undefined,
<#else>
      ${f.fieldName}: form.${f.fieldName}.trim(),
</#if>
</#if>
</#if>
</#list>
    };

    setBusy(true);
    try {
      if (editing) {
        await update${entityName}({
          ${primaryKey.fieldName}: editing.${primaryKey.fieldName},
          ...commonPayload,
<#list updateFields as f>
<#if !f.nullable && f.sensitive>
          ${f.fieldName}: form.${f.fieldName}.trim() || undefined,
</#if>
</#list>
        });
        toast.success("已保存");
      } else {
        await add${entityName}({
<#if !primaryKey.autoIncrement>
<#if primaryKey.tsType == "number">
          ${primaryKey.fieldName}: Number(form.${primaryKey.fieldName}),
<#else>
          ${primaryKey.fieldName}: form.${primaryKey.fieldName}.trim(),
</#if>
</#if>
          ...commonPayload,
<#list updateFields as f>
<#if !f.nullable && f.sensitive>
          ${f.fieldName}: form.${f.fieldName}.trim(),
</#if>
</#list>
        });
        toast.success("已新增");
      }
      onOpenChange(false);
      onSuccess();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "操作失败");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{editing ? "编辑${tableComment}" : "新增${tableComment}"}</DialogTitle>
          <DialogDescription>
            {editing ? "修改${tableComment}信息。" : "新建一条${tableComment}记录。"}
          </DialogDescription>
        </DialogHeader>

        {detailLoading ? (
          <div className="flex flex-col gap-4">
            {Array.from({ length: 4 }).map((_, i) => (
              <Skeleton key={i} className="h-9 w-full" />
            ))}
          </div>
        ) : infoError ? (
          <div className="flex flex-col items-center gap-3 py-6">
            <p className="text-sm text-muted-foreground">加载详情失败</p>
            <Button
              variant="outline"
              onClick={() => {
                setInfoError(false);
                setDetailLoading(true);
                setReloadKey((k) => k + 1);
              }}
            >
              重试
            </Button>
          </div>
        ) : (
          <div className="flex max-h-[65vh] flex-col gap-4 overflow-y-auto pr-1">
<#list createFields as f>
<#assign lowerCol = f.columnName?lower_case>
<#assign isCodeHint = (lowerCol?contains("status") || lowerCol?contains("state") || lowerCol?contains("type") || lowerCol?contains("code"))>
<#if isCodeHint>
            {/* TODO: 如需码表/状态映射，请替换为字典下拉组件 */}
</#if>
<#if f.tsType == "boolean">
            <div className="flex items-center justify-between gap-2">
              <Label className="text-sm text-muted-foreground">${f.comment}<#if !f.nullable> *</#if></Label>
              <Switch
                checked={form.${f.fieldName}}
                onCheckedChange={(checked) => set("${f.fieldName}", checked)}
              />
            </div>
<#elseif f.largeText>
            <div className="flex flex-col gap-2">
              <Label className="text-sm text-muted-foreground">${f.comment}<#if !f.nullable> *</#if></Label>
              <Textarea
                value={form.${f.fieldName}}
                onChange={(e) => set("${f.fieldName}", e.target.value)}
                placeholder="请输入${f.comment}"
                className="field-sizing-fixed h-28 resize-y"
              />
            </div>
<#elseif f.dataType == "date">
            <div className="flex flex-col gap-2">
              <Label className="text-sm text-muted-foreground">${f.comment}<#if !f.nullable> *</#if></Label>
              <Input
                type="date"
                value={form.${f.fieldName}}
                onChange={(e) => set("${f.fieldName}", e.target.value)}
                className="bg-background text-foreground dark:[color-scheme:dark]"
              />
            </div>
<#elseif f.dataType == "time">
            <div className="flex flex-col gap-2">
              <Label className="text-sm text-muted-foreground">${f.comment}<#if !f.nullable> *</#if></Label>
              <Input
                type="time"
                step="1"
                value={form.${f.fieldName}}
                onChange={(e) => set("${f.fieldName}", e.target.value)}
                className="bg-background text-foreground dark:[color-scheme:dark]"
              />
            </div>
<#elseif f.dataType == "datetime" || f.dataType == "timestamp">
            <div className="flex flex-col gap-2">
              <Label className="text-sm text-muted-foreground">${f.comment}<#if !f.nullable> *</#if></Label>
              <div className="flex items-center gap-1.5">
                <Popover
                  open={openDatePicker === "${f.fieldName}"}
                  onOpenChange={(o) => setOpenDatePicker(o ? "${f.fieldName}" : null)}
                >
                  <PopoverTrigger asChild>
                    <Button
                      type="button"
                      variant="outline"
                      className={cn(
                        "w-60 justify-start font-normal",
                        !form.${f.fieldName} && "text-muted-foreground",
                      )}
                    >
                      <CalendarIcon className="mr-2 h-4 w-4 shrink-0" />
                      <span className="truncate">
                        {form.${f.fieldName} || "选择${f.comment}"}
                      </span>
                    </Button>
                  </PopoverTrigger>
                  <PopoverContent className="w-auto p-0" align="start">
                    <Calendar
                      mode="single"
                      selected={parseDateTime(form.${f.fieldName})}
                      onSelect={(d) => {
                        if (!d) return;
                        const base = format(d, "yyyy-MM-dd");
                        const keep =
                          (form.${f.fieldName}.includes(" ")
                            ? form.${f.fieldName}.split(" ")[1]
                            : "") || "00:00:00";
                        set("${f.fieldName}", `${r"${base}"} ${r"${normalizeTime(keep)}"}`);
                      }}
                    />
                    <div className="border-t p-2">
                      <Input
                        type="time"
                        step="1"
                        value={
                          form.${f.fieldName}.includes(" ")
                            ? form.${f.fieldName}.split(" ")[1]
                            : ""
                        }
                        onChange={(e) => {
                          const base = form.${f.fieldName}
                            ? form.${f.fieldName}.split(" ")[0]
                            : format(new Date(), "yyyy-MM-dd");
                          const timePart = normalizeTime(e.target.value);
                          set(
                            "${f.fieldName}",
                            timePart ? `${r"${base}"} ${r"${timePart}"}` : "",
                          );
                        }}
                        className="bg-background text-foreground dark:[color-scheme:dark]"
                      />
                    </div>
                  </PopoverContent>
                </Popover>
                {form.${f.fieldName} && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground"
                    onClick={() => set("${f.fieldName}", "")}
                    aria-label="清除${f.comment}"
                  >
                    <X className="h-4 w-4" />
                  </Button>
                )}
              </div>
            </div>
<#elseif f.tsType == "number">
            <div className="flex flex-col gap-2">
              <Label className="text-sm text-muted-foreground">${f.comment}<#if !f.nullable> *</#if></Label>
              <Input
                type="number"
                step="any"
                value={form.${f.fieldName}}
                onChange={(e) => set("${f.fieldName}", e.target.value)}
<#if f.primaryKey>
                disabled={!!editing}
</#if>
                placeholder="请输入${f.comment}"
              />
            </div>
<#else>
            <div className="flex flex-col gap-2">
              <Label className="text-sm text-muted-foreground"><#if !f.nullable && f.sensitive>{editing ? "${f.comment}" : "${f.comment} *"}<#else>${f.comment}<#if !f.nullable || f.primaryKey> *</#if></#if></Label>
              <Input
<#if f.sensitive>
                type="password"
</#if>
                value={form.${f.fieldName}}
                onChange={(e) => set("${f.fieldName}", e.target.value)}
<#if f.primaryKey>
                disabled={!!editing}
</#if>
<#if f.maxLength?? && (f.maxLength > 0)>
                maxLength={${f.maxLength?c}}
</#if>
<#if f.sensitive>
                placeholder={editing ? "留空则保留原值" : "请输入${f.comment}"}
<#else>
                placeholder="请输入${f.comment}"
</#if>
              />
            </div>
</#if>
</#list>
          </div>
        )}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            onClick={submit}
            disabled={busy || detailLoading || infoError}
          >
            {busy ? "保存中…" : "保存"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
