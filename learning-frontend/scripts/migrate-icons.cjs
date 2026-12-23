#!/usr/bin/env node
/**
 * Lucide Icon Migration Script
 * 将 Element Plus 图标批量替换为 Lucide 图标
 */

const fs = require('fs');
const path = require('path');

// Element Plus 图标到 Lucide 图标的映射
const iconMapping = {
    // 用户相关
    'User': 'User',
    'UserFilled': 'User',

    // 文档/阅读
    'Reading': 'BookOpen',
    'Document': 'FileText',
    'FolderOpened': 'FolderOpen',

    // 操作
    'Search': 'Search',
    'Plus': 'Plus',
    'Check': 'Check',
    'Close': 'X',
    'Delete': 'Trash2',
    'Edit': 'Edit',
    'EditPen': 'Pencil',
    'Select': 'CheckSquare',
    'MoreFilled': 'MoreHorizontal',
    'ArrowRight': 'ChevronRight',
    'ArrowLeft': 'ChevronLeft',
    'Refresh': 'RefreshCw',
    'Download': 'Download',
    'Upload': 'Upload',
    'UploadFilled': 'Upload',

    // 视图
    'Grid': 'Grid3x3',
    'List': 'List',
    'Menu': 'Menu',

    // 媒体
    'VideoPlay': 'Play',
    'Headset': 'Headphones',
    'Picture': 'Image',

    // 数据/图表
    'DataAnalysis': 'BarChart3',
    'TrendCharts': 'TrendingUp',
    'DataBoard': 'LayoutDashboard',

    // 状态
    'Loading': 'Loader2',
    'Warning': 'AlertTriangle',
    'WarningFilled': 'AlertTriangle',
    'CircleCheck': 'CheckCircle',

    // 时间
    'Clock': 'Clock',
    'Timer': 'Timer',

    // 建筑/组织
    'OfficeBuilding': 'Building',
    'Monitor': 'Monitor',

    // 通知
    'Bell': 'Bell',

    // 其他
    'MagicStick': 'Wand2',
    'Iphone': 'Smartphone',
    'Message': 'MessageSquare',
    'Key': 'KeyRound',
    'Lock': 'Lock',
    'Moon': 'Moon',
    'Sunny': 'Sun',
    'HomeFilled': 'Home',
};

// 需要处理的文件列表
const filesToProcess = [
    'src/views/Onboarding.vue',
    'src/views/PodcastsPage.vue',
    'src/views/Courses.vue',
    'src/views/LearningPath.vue',
    'src/views/Home.vue',
    'src/views/Me.vue',
    'src/views/Admin.vue',
    'src/views/CourseDetail.vue',
    'src/views/Assistant.vue',
    'src/views/Notices.vue',
    'src/views/teach/components/TeachResourcePanel.vue',
    'src/views/admin/pages/AdminDashboard.vue',
    'src/views/teach/pages/TeachClassesPage.vue',
    'src/views/admin/pages/AdminProfilePage.vue',
    'src/views/admin/pages/AdminCoursesPage.vue',
    'src/views/admin/pages/AdminClassesPage.vue',
    'src/views/teach/pages/TeachOverview.vue',
    'src/views/admin/pages/AdminUsersPage.vue',
    'src/views/teach/pages/TeachResourcesPage.vue',
    'src/views/teach/pages/TeachCoursesPage.vue',
    'src/views/admin/pages/AdminNoticesPage.vue',
    'src/views/teach/pages/TeachAssignmentsPage.vue',
    'src/views/admin/pages/AdminRagPage.vue',
    'src/views/teach/pages/TeachAnalyticsDashboard.vue',
    'src/views/teach/pages/TeachKnowledgeGraphPage.vue',
    'src/views/teach/pages/TeachActivityLogPage.vue',
    'src/views/teach/components/TeachCoursePanel.vue',
    'src/views/teach/components/TeachAnalytics.vue',
    'src/views/teach/components/TeachQuestionGenerator.vue',
    'src/components/CourseCard.vue',
    'src/components/KnowledgeGraph.vue',
    'src/components/InteractiveLearning.vue',
    'src/components/LearningProgress.vue',
    'src/components/ui/UiEmpty.vue',
];

const baseDir = '/home/mhr5933/work/xuexitong/learning-frontend';

function processFile(filePath) {
    const fullPath = path.join(baseDir, filePath);
    if (!fs.existsSync(fullPath)) {
        console.log(`Skip: ${filePath} (not found)`);
        return;
    }

    let content = fs.readFileSync(fullPath, 'utf8');
    let modified = false;

    // 1. 替换导入语句
    const importRegex = /import\s*\{([^}]+)\}\s*from\s*['"]@element-plus\/icons-vue['"]/g;

    content = content.replace(importRegex, (match, imports) => {
        modified = true;
        const iconNames = imports.split(',').map(s => s.trim()).filter(Boolean);
        const lucideIcons = iconNames.map(name => {
            const cleanName = name.split(' as ')[0].trim();
            const mappedIcon = iconMapping[cleanName] || cleanName;
            // Handle alias cases
            if (name.includes(' as ')) {
                const alias = name.split(' as ')[1].trim();
                return `${mappedIcon} as ${alias}`;
            }
            // Special case: Menu conflicts with HTML element
            if (mappedIcon === 'Menu') return 'Menu as MenuIcon';
            return mappedIcon;
        });

        // 去重
        const uniqueIcons = [...new Set(lucideIcons)];
        return `import { ${uniqueIcons.join(', ')} } from 'lucide-vue-next'`;
    });

    // 2. 替换模板中的 <el-icon> 包装
    // Pattern: <el-icon ...><IconName /></el-icon> => <IconName :size="20" />
    const elIconRegex = /<el-icon([^>]*)>\s*<(\w+)\s*\/>\s*<\/el-icon>/g;

    content = content.replace(elIconRegex, (match, attrs, iconName) => {
        modified = true;
        const mappedIcon = iconMapping[iconName] || iconName;
        const finalIcon = mappedIcon === 'Menu' ? 'MenuIcon' : mappedIcon;

        // 提取 class 属性
        const classMatch = attrs.match(/class="([^"]+)"/);
        const classAttr = classMatch ? ` class="${classMatch[1]}"` : '';

        return `<${finalIcon}${classAttr} :size="20" />`;
    });

    if (modified) {
        fs.writeFileSync(fullPath, content, 'utf8');
        console.log(`✓ Updated: ${filePath}`);
    } else {
        console.log(`- No changes: ${filePath}`);
    }
}

console.log('Starting Lucide icon migration...\n');

filesToProcess.forEach(file => {
    try {
        processFile(file);
    } catch (err) {
        console.error(`Error processing ${file}:`, err.message);
    }
});

console.log('\nMigration complete!');
