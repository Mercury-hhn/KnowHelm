#!/usr/bin/env node
/**
 * Fix invalid Lucide icon names
 * 修复不兼容的 Lucide 图标名称
 */

const fs = require('fs');
const path = require('path');
const glob = require('glob');

// 需要替换的无效图标名称到有效 Lucide 名称的映射
const invalidToValid = {
    // Element Plus 特有图标替换为 Lucide 等效
    'ChatDotRound': 'Bot',
    'BellFilled': 'Bell',
    'StarFilled': 'Star',
    'SuccessFilled': 'CheckCircle',
    'InfoFilled': 'Info',
    'PictureFilled': 'ImageIcon',
    'RefreshRight': 'RefreshCw',
    'DataLine': 'LineChart',
    'DocumentAdd': 'FilePlus',
    'DocumentRemove': 'FileMinus',
    'Notification': 'Bell',
    'Setting': 'Settings',
    'SwitchButton': 'ToggleLeft',
    'Ticket': 'Ticket',
    'School': 'GraduationCap',
    'Share': 'Share2',
    'LinkasLinkIcon': 'Link',
    'MenuasMenuIcon': 'Menu as MenuIcon',
    'Image': 'ImageIcon',
    'TrendingUp': 'TrendingUp',
};

const baseDir = '/home/mhr5933/work/xuexitong/learning-frontend/src';

// 从 node_modules 中获取实际的 Lucide 图标列表
let validLucideIcons = [];
try {
    const lucideExports = require('/home/mhr5933/work/xuexitong/learning-frontend/node_modules/lucide-vue-next/dist/cjs/lucide-vue-next.js');
    validLucideIcons = Object.keys(lucideExports);
} catch (e) {
    console.log('Cannot load lucide icons list, using manual list');
    validLucideIcons = [
        'Bot', 'User', 'Lock', 'Mail', 'Key', 'KeyRound', 'Monitor', 'Smartphone',
        'MessageSquare', 'Menu', 'X', 'AlertTriangle', 'Moon', 'Sun', 'Home',
        'List', 'LayoutDashboard', 'Search', 'Plus', 'Check', 'Trash2', 'Edit',
        'Pencil', 'CheckSquare', 'MoreHorizontal', 'ChevronRight', 'ChevronLeft',
        'RefreshCw', 'Download', 'Upload', 'Play', 'Headphones', 'Grid3x3',
        'BarChart3', 'TrendingUp', 'Loader2', 'Clock', 'Timer', 'Building',
        'Bell', 'Wand2', 'FileText', 'FolderOpen', 'Send', 'HelpCircle',
        'CheckCircle', 'Info', 'Star', 'Calendar', 'ArrowDown', 'ZoomIn',
        'ZoomOut', 'BookOpen', 'Trophy', 'Link', 'Share2', 'Settings',
        'ToggleLeft', 'FilePlus', 'FileMinus', 'LineChart', 'GraduationCap',
        'ImageIcon', 'Ticket'
    ];
}

function fixFile(filePath) {
    let content = fs.readFileSync(filePath, 'utf8');
    let modified = false;

    // 替换导入中的无效图标名称
    for (const [invalid, valid] of Object.entries(invalidToValid)) {
        if (content.includes(invalid)) {
            // 替换导入语句中的图标名称
            const importRegex = new RegExp(`\\b${invalid}\\b`, 'g');
            const newContent = content.replace(importRegex, valid);
            if (newContent !== content) {
                content = newContent;
                modified = true;
                console.log(`  Fixed: ${invalid} -> ${valid}`);
            }
        }
    }

    if (modified) {
        fs.writeFileSync(filePath, content, 'utf8');
        return true;
    }
    return false;
}

console.log('Fixing invalid Lucide icon names...\n');

// 获取所有 Vue 文件
const files = glob.sync('**/*.vue', { cwd: baseDir });
let fixedCount = 0;

files.forEach(file => {
    const fullPath = path.join(baseDir, file);
    try {
        if (fixFile(fullPath)) {
            console.log(`✓ Fixed: ${file}`);
            fixedCount++;
        }
    } catch (err) {
        console.error(`Error processing ${file}:`, err.message);
    }
});

console.log(`\nFixed ${fixedCount} files.`);
