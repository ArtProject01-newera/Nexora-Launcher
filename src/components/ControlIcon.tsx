import {
  ArrowDown,
  ArrowLeft,
  ArrowRight,
  ArrowUp,
  Box,
  Bug,
  Camera,
  ChevronUp,
  Crosshair,
  EyeOff,
  Footprints,
  Hand,
  Maximize2,
  Menu,
  MessageSquare,
  MousePointer2,
  Package,
  Shield,
  Sword,
  Trash2,
  Users,
  Video,
  Zap,
} from 'lucide-react';
import type { ControlIconId } from '../types';

export function ControlIcon({
  icon,
  className = 'h-3.5 w-3.5',
}: {
  icon?: ControlIconId;
  className?: string;
}) {
  switch (icon) {
    case 'jump':
      return <ChevronUp className={className} />;
    case 'sneak':
      return <Shield className={className} />;
    case 'sprint':
      return <Zap className={className} />;
    case 'attack':
      return <Sword className={className} />;
    case 'use':
      return <Crosshair className={className} />;
    case 'place':
      return <Box className={className} />;
    case 'interact':
      return <Hand className={className} />;
    case 'inventory':
      return <Package className={className} />;
    case 'drop':
      return <Trash2 className={className} />;
    case 'chat':
      return <MessageSquare className={className} />;
    case 'menu':
      return <Menu className={className} />;
    case 'hud':
      return <EyeOff className={className} />;
    case 'screenshot':
      return <Camera className={className} />;
    case 'debug':
      return <Bug className={className} />;
    case 'camera':
      return <Video className={className} />;
    case 'fullscreen':
      return <Maximize2 className={className} />;
    case 'tab':
      return <Users className={className} />;
    case 'dpad_up':
      return <ArrowUp className={className} />;
    case 'dpad_down':
      return <ArrowDown className={className} />;
    case 'dpad_left':
      return <ArrowLeft className={className} />;
    case 'dpad_right':
      return <ArrowRight className={className} />;
    case 'move':
      return <Footprints className={className} />;
    case 'mouse':
      return <MousePointer2 className={className} />;
    default:
      return null;
  }
}
