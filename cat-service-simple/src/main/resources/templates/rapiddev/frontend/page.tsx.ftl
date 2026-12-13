<#assign tableFields = []>
<#assign hasBooleanCol = false>
<#list voFields as f>
<#if !f.largeText && !(f.primaryKey && f.autoIncrement)>
<#assign tableFields = tableFields + [f]>
<#if f.tsType == "boolean">
<#assign hasBooleanCol = true>
</#if>
</#if>
</#list>
<#if tableFields?size == 0>
<#assign tableFields = [primaryKey]>
</#if>
<#assign colCount = tableFields?size + 1>
"use client";

import { useEffect, useState } from "react";
import { Pencil, Plus, RotateCcw, Search, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { use${entityName}Page } from "@/hooks/use${entityName}Page";
import { remove${entityName} } from "@/lib/api/${entityVarName}";
import { ApiError } from "@/lib/api";
<#if hasBooleanCol>
import { Badge } from "@/components/ui/badge";
</#if>
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { DataPagination } from "@/components/DataPagination";
import { TableEmptyRow } from "@/components/TableEmptyRow";
import type { ${entityName} } from "@/types";
import { ${entityName}FormDialog } from "./_components/${entityName}FormDialog";

// ${tableComment}管理：扁平列表 + 搜索 + 分页 + 新增/编辑（${entityName}FormDialog）+ 删除（AlertDialog）。
// 路由权限由 app/console/layout.tsx 的 RequireAdmin 统一守卫（需在「菜单管理」注册 /console/${kebabName}）。
export default function ${entityName}ManagerPage() {
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [current, setCurrent] = useState(1);
  const [size, setSize] = useState(10);
  const [refreshKey, setRefreshKey] = useState(0);

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<${entityName} | null>(null);
  const [deleting, setDeleting] = useState<${entityName} | null>(null);
  const [deletingBusy, setDeletingBusy] = useState(false);

  useEffect(() => {
    const t = setTimeout(() => {
      setSearch(searchInput);
      setCurrent(1);
    }, 300);
    return () => clearTimeout(t);
  }, [searchInput]);

  const { page, loading } = use${entityName}Page({
    search,
    current,
    size,
    refreshKey,
  });

  const records = page?.records ?? [];
  const total = page?.total ?? 0;

  function openAdd() {
    setEditing(null);
    setFormOpen(true);
  }
  function openEdit(record: ${entityName}) {
    setEditing(record);
    setFormOpen(true);
  }
  function handleMutated() {
    setRefreshKey((k) => k + 1);
  }

  async function confirmDelete() {
    if (!deleting || deletingBusy) return;
    setDeletingBusy(true);
    try {
      await remove${entityName}(deleting.${primaryKey.fieldName});
      toast.success("已删除");
      setDeleting(null);
      handleMutated();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "删除失败");
    } finally {
      setDeletingBusy(false);
    }
  }

  function reset() {
    setSearchInput("");
    setSearch("");
    setCurrent(1);
  }

  const colCount = ${colCount};

  return (
    <div className="flex h-full flex-col gap-4">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-page-title font-semibold">${tableComment}</h1>
        <Button onClick={openAdd} size="sm" className="ml-auto">
          <Plus className="h-4 w-4" />
          新增${tableComment}
        </Button>
      </div>

      {/* 筛选 */}
      <div className="flex flex-wrap items-center gap-2">
        <div className="relative">
          <Search className="absolute left-2 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="<#if (searchableFields?size > 0)>搜索<#list searchableFields as sf>${sf.comment}<#sep> / </#list><#else>搜索关键字</#if>"
            className="h-9 w-56 pl-8"
          />
        </div>
        <Button
          variant="ghost"
          size="sm"
          onClick={reset}
          className="text-muted-foreground"
        >
          <RotateCcw className="h-4 w-4" />
          重置
        </Button>
      </div>

      {/* 表格 */}
      <div className="min-h-0 flex-1 overflow-auto rounded-lg border">
        <Table>
          <TableHeader>
            <TableRow className="hover:bg-transparent">
<#list tableFields as f>
<#if f.createTimeField || f.updateTimeField>
              <TableHead className="hidden md:table-cell">${f.comment}</TableHead>
<#elseif f.dataType == "date" || f.dataType == "time" || f.dataType == "datetime" || f.dataType == "timestamp">
              <TableHead className="hidden lg:table-cell">${f.comment}</TableHead>
<#else>
              <TableHead>${f.comment}</TableHead>
</#if>
</#list>
              <TableHead className="w-24 text-right">操作</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {loading ? (
              Array.from({ length: 5 }).map((_, i) => (
                <TableRow key={i}>
<#list tableFields as f>
<#if f.createTimeField || f.updateTimeField>
                  <TableCell className="hidden md:table-cell">
                    <Skeleton className="h-6 w-full" />
                  </TableCell>
<#elseif f.dataType == "date" || f.dataType == "time" || f.dataType == "datetime" || f.dataType == "timestamp">
                  <TableCell className="hidden lg:table-cell">
                    <Skeleton className="h-6 w-full" />
                  </TableCell>
<#else>
                  <TableCell>
                    <Skeleton className="h-6 w-full" />
                  </TableCell>
</#if>
</#list>
                  <TableCell>
                    <Skeleton className="h-6 w-full" />
                  </TableCell>
                </TableRow>
              ))
            ) : records.length === 0 ? (
              <TableEmptyRow
                colSpan={colCount}
                title="暂无${tableComment}"
                description="调整搜索条件，或点右上角新增。"
              />
            ) : (
              records.map((record) => (
                <TableRow key={record.${primaryKey.fieldName}} className="group">
<#list tableFields as f>
<#assign lowerCol = f.columnName?lower_case>
<#assign isCodeHint = (lowerCol?contains("status") || lowerCol?contains("state") || lowerCol?contains("type") || lowerCol?contains("code"))>
<#if isCodeHint>
                  {/* TODO: 如需码表/状态映射，请替换为字典 Badge */}
</#if>
<#if f.createTimeField || f.updateTimeField>
                  <TableCell className="hidden text-xs tabular-nums text-muted-foreground md:table-cell">
                    {record.${f.fieldName} ?? "-"}
                  </TableCell>
<#elseif f.dataType == "date" || f.dataType == "time" || f.dataType == "datetime" || f.dataType == "timestamp">
                  <TableCell className="hidden text-xs tabular-nums text-muted-foreground lg:table-cell">
                    {record.${f.fieldName} ?? "-"}
                  </TableCell>
<#elseif f.tsType == "boolean">
                  <TableCell>
                    <Badge variant={record.${f.fieldName} ? "default" : "secondary"}>
                      {record.${f.fieldName} ? "是" : "否"}
                    </Badge>
                  </TableCell>
<#elseif f.tsType == "number">
                  <TableCell className="tabular-nums text-sm">
                    {record.${f.fieldName} ?? "-"}
                  </TableCell>
<#elseif f.fieldName == displayTitleField.fieldName>
                  <TableCell className="max-w-64 truncate text-sm font-medium">
                    {record.${f.fieldName} ?? "-"}
                  </TableCell>
<#else>
                  <TableCell className="max-w-40 truncate text-sm text-muted-foreground">
                    {record.${f.fieldName} ?? "-"}
                  </TableCell>
</#if>
</#list>
                  <TableCell className="text-right">
                    <div className="flex justify-end gap-1 opacity-60 transition-opacity group-hover:opacity-100">
                      <Button
                        variant="ghost"
                        size="icon"
                        className="h-8 w-8"
                        onClick={() => openEdit(record)}
                        aria-label="编辑"
                      >
                        <Pencil className="h-4 w-4" />
                      </Button>
                      <Button
                        variant="ghost"
                        size="icon"
                        className="h-8 w-8 text-muted-foreground hover:text-destructive"
                        onClick={() => setDeleting(record)}
                        aria-label="删除"
                      >
                        <Trash2 className="h-4 w-4" />
                      </Button>
                    </div>
                  </TableCell>
                </TableRow>
              ))
            )}
          </TableBody>
        </Table>
      </div>

      {/* 分页 */}
      <DataPagination
        current={current}
        size={size}
        total={total}
        onCurrentChange={setCurrent}
        onSizeChange={(s) => {
          setSize(s);
          setCurrent(1);
        }}
      />

      <${entityName}FormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        editing={editing}
        onSuccess={handleMutated}
      />

      <AlertDialog
        open={!!deleting}
        onOpenChange={(o) => {
          if (!o && !deletingBusy) setDeleting(null);
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              确认删除「{deleting?.${displayTitleField.fieldName}}」？
            </AlertDialogTitle>
            <AlertDialogDescription>此操作不可撤销。</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={deletingBusy}>取消</AlertDialogCancel>
            <AlertDialogAction
              disabled={deletingBusy}
              onClick={(e) => {
                e.preventDefault();
                void confirmDelete();
              }}
            >
              {deletingBusy ? "删除中…" : "删除"}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}
